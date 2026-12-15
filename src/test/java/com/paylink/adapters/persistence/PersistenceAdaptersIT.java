package com.paylink.adapters.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.IdempotencyKeyRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.persistence.entity.PaymentStateHistoryRecord;
import com.paylink.adapters.persistence.entity.UserRecord;
import com.paylink.adapters.persistence.entity.WalletRecord;
import com.paylink.adapters.persistence.repository.BillerJdbcRepository;
import com.paylink.adapters.persistence.repository.PaymentJdbcRepository;
import com.paylink.adapters.persistence.repository.UserJdbcRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@Testcontainers
class PersistenceAdaptersIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @Autowired
    private WalletPersistenceAdapter walletAdapter;

    @Autowired
    private PaymentPersistenceAdapter paymentAdapter;

    @Autowired
    private UserJdbcRepository userRepo;

    @Autowired
    private BillerJdbcRepository billerRepo;

    @Autowired
    private PaymentJdbcRepository paymentRepo;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UserRecord customer;
    private UserRecord agent;
    private UserRecord systemUser;
    private WalletRecord customerWallet;
    private WalletRecord agentWallet;
    private WalletRecord systemWallet;
    private BillerRecord electroBiller;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute(
                "TRUNCATE TABLE audit_logs, refund_requests, reconciliation_differences, settlement_records, "
                        + "settlement_files, fraud_events, notifications, notification_templates, app_settings, "
                        + "promotions, fee_tiers, fee_rules, biller_requests, idempotency_keys, "
                        + "payment_state_history, holds, ledger_entries, topups, payments, "
                        + "biller_input_fields, billers, wallets, users RESTART IDENTITY CASCADE");

        customer = userRepo.save(new UserRecord(
                null, "Sara", "01011111111", "sara@paylink.eg", "hash", "CUSTOMER", "BASIC", "ACTIVE", null));
        agent = userRepo.save(new UserRecord(
                null, "Shop Agent", "01022222222", "agent@paylink.eg", "hash", "AGENT", "VERIFIED", "ACTIVE", null));
        systemUser = userRepo.save(new UserRecord(
                null, "PayLink System", "00000000000", "sys@paylink.eg", "hash", "SYSTEM", "VERIFIED", "ACTIVE", null));

        customerWallet = walletAdapter.createWallet(customer.id(), "EGP");
        agentWallet = walletAdapter.createWallet(agent.id(), "EGP");
        systemWallet = walletAdapter.createWallet(systemUser.id(), "EGP");

        electroBiller = billerRepo.save(new BillerRecord(
                null, "ELECTRO", "ElectroCo", "ELECTRICITY", "REST",
                new BigDecimal("5.00"), new BigDecimal("10000.00"), true));
    }

    private PaymentRecord createPayment(String reference, BigDecimal billAmount, BigDecimal feeAmount) {
        BigDecimal total = billAmount.add(feeAmount);
        PaymentRecord record = new PaymentRecord(
                null, reference, customer.id(), agent.id(), electroBiller.id(),
                "BILL-100", billAmount, feeAmount, total, "INITIATED", null,
                null, Instant.now(), Instant.now());
        return paymentAdapter.savePaymentWithTransition(record, null, "Payment initiated");
    }

    @Test
    void ledgerBalanceDerivationShouldComputeBalancesFromLedgerEntries() {
        walletAdapter.topUp(customer.id(), null, "CARD", new BigDecimal("500.00"));
        assertEquals(0, new BigDecimal("500.00").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, BigDecimal.ZERO.compareTo(walletAdapter.getHeldBalance(customerWallet.id())));

        PaymentRecord payment = createPayment("PL-LEDGER-001", new BigDecimal("350.00"), new BigDecimal("2.50"));
        walletAdapter.holdFunds(customer.id(), payment.id(), new BigDecimal("352.50"));

        assertEquals(0, new BigDecimal("147.50").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, new BigDecimal("352.50").compareTo(walletAdapter.getHeldBalance(customerWallet.id())));

        // Capture hold: 2.50 fee split into 1.00 agent commission (40%) and 1.50 system net fee
        walletAdapter.captureHold(
                payment.id(), systemWallet.id(), new BigDecimal("2.50"),
                agentWallet.id(), new BigDecimal("1.00"));

        assertEquals(0, new BigDecimal("147.50").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, BigDecimal.ZERO.compareTo(walletAdapter.getHeldBalance(customerWallet.id())));
        assertEquals(0, new BigDecimal("1.50").compareTo(walletAdapter.getAvailableBalance(systemWallet.id())));
        assertEquals(0, new BigDecimal("1.00").compareTo(walletAdapter.getAvailableBalance(agentWallet.id())));
        assertEquals(4, walletAdapter.getLedgerHistory(customerWallet.id()).size());
    }

    @Test
    void concurrentPaymentsShouldPreventOverdraftViaPessimisticLock() throws Exception {
        walletAdapter.topUp(customer.id(), null, "CARD", new BigDecimal("400.00"));
        PaymentRecord p1 = createPayment("PL-CONC-001", new BigDecimal("350.00"), new BigDecimal("2.50"));
        PaymentRecord p2 = createPayment("PL-CONC-002", new BigDecimal("350.00"), new BigDecimal("2.50"));

        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> f1 = executor.submit(() -> {
                await(startGate);
                try {
                    walletAdapter.holdFunds(customer.id(), p1.id(), new BigDecimal("352.50"));
                    successCount.incrementAndGet();
                } catch (IllegalStateException ex) {
                    failureCount.incrementAndGet();
                }
            });

            Future<?> f2 = executor.submit(() -> {
                await(startGate);
                try {
                    walletAdapter.holdFunds(customer.id(), p2.id(), new BigDecimal("352.50"));
                    successCount.incrementAndGet();
                } catch (IllegalStateException ex) {
                    failureCount.incrementAndGet();
                }
            });

            startGate.countDown();
            f1.get();
            f2.get();
        }

        assertEquals(1, successCount.get(), "Exactly one payment should hold funds");
        assertEquals(1, failureCount.get(), "Second concurrent payment must be rejected");
        BigDecimal finalAvailable = walletAdapter.getAvailableBalance(customerWallet.id());
        assertTrue(finalAvailable.compareTo(BigDecimal.ZERO) >= 0, "Available balance must never go negative");
        assertEquals(0, new BigDecimal("47.50").compareTo(finalAvailable));
        assertEquals(0, new BigDecimal("352.50").compareTo(walletAdapter.getHeldBalance(customerWallet.id())));
    }

    @Test
    void holdReleaseShouldBeIdempotentWhenCalledMultipleTimes() {
        walletAdapter.topUp(customer.id(), null, "CARD", new BigDecimal("500.00"));
        PaymentRecord payment = createPayment("PL-REL-001", new BigDecimal("200.00"), new BigDecimal("2.50"));
        walletAdapter.holdFunds(customer.id(), payment.id(), new BigDecimal("202.50"));

        walletAdapter.releaseHold(payment.id());
        walletAdapter.releaseHold(payment.id());

        assertEquals(0, new BigDecimal("500.00").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, BigDecimal.ZERO.compareTo(walletAdapter.getHeldBalance(customerWallet.id())));
        // 1 TOPUP + 2 HOLD entries + 2 RELEASE entries = 5 total entries (no duplicate release entries)
        assertEquals(5, walletAdapter.getLedgerHistory(customerWallet.id()).size());
    }

    @Test
    void optimisticLockingAndStateHistoryShouldTrackTransitionsAndDetectStaleWrites() {
        PaymentRecord initiated = createPayment("PL-OPT-001", new BigDecimal("100.00"), new BigDecimal("2.50"));

        PaymentRecord fundsHeld = new PaymentRecord(
                initiated.id(), initiated.reference(), initiated.userId(), initiated.agentId(),
                initiated.billerId(), initiated.billNumber(), initiated.billAmount(),
                initiated.feeAmount(), initiated.totalAmount(), "FUNDS_HELD", null,
                initiated.version(), initiated.createdAt(), Instant.now());
        PaymentRecord updated = paymentAdapter.savePaymentWithTransition(fundsHeld, "INITIATED", "Funds held");

        List<PaymentStateHistoryRecord> history = paymentAdapter.getStateHistory(initiated.id());
        assertEquals(2, history.size());
        assertEquals("INITIATED", history.get(0).toState());
        assertEquals("FUNDS_HELD", history.get(1).toState());

        // Attempt to save using stale version from 'initiated'
        PaymentRecord staleWrite = new PaymentRecord(
                initiated.id(), initiated.reference(), initiated.userId(), initiated.agentId(),
                initiated.billerId(), initiated.billNumber(), initiated.billAmount(),
                initiated.feeAmount(), initiated.totalAmount(), "SENT_TO_BILLER", null,
                initiated.version(), initiated.createdAt(), Instant.now());

        assertThrows(OptimisticLockingFailureException.class, () -> paymentRepo.save(staleWrite));
        assertEquals("FUNDS_HELD", paymentAdapter.findByReference("PL-OPT-001").orElseThrow().state());
        assertTrue(updated.version() > initiated.version());
    }

    @Test
    void idempotencyKeyStorageShouldReturnOriginalStoredResult() {
        PaymentRecord payment = createPayment("PL-IDEM-001", new BigDecimal("120.00"), new BigDecimal("2.50"));
        String key = "idem-uuid-987654";
        String jsonSnapshot = "{\"reference\":\"PL-IDEM-001\",\"state\":\"INITIATED\"}";

        paymentAdapter.saveIdempotencyKey(
                new IdempotencyKeyRecord(key, customer.id(), payment.id(), "sha256-abc", jsonSnapshot));

        IdempotencyKeyRecord fetched = paymentAdapter.findIdempotencyKey(key).orElseThrow();
        assertEquals(payment.id(), fetched.paymentId());
        assertEquals(jsonSnapshot, fetched.storedResponse());
    }

    private void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
