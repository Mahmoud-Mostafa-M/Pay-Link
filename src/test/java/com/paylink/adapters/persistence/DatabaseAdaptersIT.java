package com.paylink.adapters.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.paylink.adapters.persistence.entity.AuditLogRecord;
import com.paylink.adapters.persistence.entity.BillerInputFieldRecord;
import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.FeeRuleRecord;
import com.paylink.adapters.persistence.entity.FeeTierRecord;
import com.paylink.adapters.persistence.entity.FraudEventRecord;
import com.paylink.adapters.persistence.entity.IdempotencyKeyRecord;
import com.paylink.adapters.persistence.entity.NotificationRecord;
import com.paylink.adapters.persistence.entity.NotificationTemplateRecord;
import com.paylink.adapters.persistence.entity.OutboxEventRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.persistence.entity.PaymentSnapshotRecord;
import com.paylink.adapters.persistence.entity.PaymentStateHistoryRecord;
import com.paylink.adapters.persistence.entity.PromotionRecord;
import com.paylink.adapters.persistence.entity.ReconciliationDifferenceRecord;
import com.paylink.adapters.persistence.entity.SettlementFileRecord;
import com.paylink.adapters.persistence.entity.SettlementRecord;
import com.paylink.adapters.persistence.entity.UserRecord;
import com.paylink.adapters.persistence.entity.WalletRecord;
import com.paylink.adapters.persistence.repository.PaymentJdbcRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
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
class DatabaseAdaptersIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @Autowired
    private WalletPersistenceAdapter walletAdapter;

    @Autowired
    private PaymentPersistenceAdapter paymentAdapter;

    @Autowired
    private CatalogAndFeesPersistenceAdapter catalogAndFeesAdapter;

    @Autowired
    private NotificationAndReconciliationPersistenceAdapter notifAndReconAdapter;

    @Autowired
    private PaymentJdbcRepository paymentRepo;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UserRecord customer;
    private UserRecord agent;
    private WalletRecord customerWallet;
    private WalletRecord agentWallet;
    private WalletRecord systemWallet;
    private BillerRecord electroBiller;

    @BeforeEach
    void resetSchemas() {
        jdbcTemplate.execute(
                "TRUNCATE TABLE audit.audit_logs, reconciliation.reconciliation_differences, "
                        + "reconciliation.settlement_records, reconciliation.settlement_files, "
                        + "reconciliation.payment_snapshots, notifications.notifications, "
                        + "notifications.notification_templates, fraud.fraud_events, fees.promotions, "
                        + "fees.fee_tiers, fees.fee_rules, integrations.biller_requests, "
                        + "payments.outbox_events, payments.refund_requests, payments.idempotency_keys, "
                        + "payments.payment_state_history, payments.payments, catalog.biller_input_fields, "
                        + "catalog.billers, accounts.holds, accounts.ledger_entries, accounts.topups, "
                        + "accounts.wallets, accounts.users RESTART IDENTITY CASCADE");

        UserRecord systemUser = walletAdapter.registerAccount(
                new UserRecord(null, "PayLink System", "00000000000", "sys@paylink.eg",
                        "hash", "SYSTEM", "VERIFIED", "ACTIVE", null),
                true);
        customer = walletAdapter.registerAccount(
                new UserRecord(null, "Sara", "01011111111", "sara@paylink.eg",
                        "hash", "CUSTOMER", "BASIC", "ACTIVE", null),
                true);
        agent = walletAdapter.registerAccount(
                new UserRecord(null, "Retail Agent", "01022222222", "agent@paylink.eg",
                        "hash", "AGENT", "VERIFIED", "ACTIVE", null),
                true);

        systemWallet = walletAdapter.findWalletByUserId(systemUser.id()).orElseThrow();
        customerWallet = walletAdapter.findWalletByUserId(customer.id()).orElseThrow();
        agentWallet = walletAdapter.findWalletByUserId(agent.id()).orElseThrow();

        electroBiller = catalogAndFeesAdapter.saveBiller(new BillerRecord(
                null, "ELECTRO", "ElectroCo", "ELECTRICITY", "REST",
                new BigDecimal("5.00"), new BigDecimal("10000.00"), true));
    }

    private PaymentRecord initPayment(String reference, BigDecimal billAmount, BigDecimal feeAmount) {
        BigDecimal total = billAmount.add(feeAmount);
        PaymentRecord record = new PaymentRecord(
                null, reference, customer.id(), agent.id(), electroBiller.id(), "ELECTRICITY", "MTR-1001",
                "MTR-1001", billAmount, feeAmount, total, "INITIATED", null,
                null, Instant.now(), Instant.now());
        return paymentAdapter.savePaymentWithTransition(record, null, "Payment initiated");
    }

    @Test
    void ledgerBalanceDerivationShouldComputeBalancesAndSplitCommissions() {
        walletAdapter.topUp(customer.id(), null, "CARD", new BigDecimal("500.00"));
        assertEquals(0, new BigDecimal("500.00").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, BigDecimal.ZERO.compareTo(walletAdapter.getHeldBalance(customerWallet.id())));

        PaymentRecord payment = initPayment("PL-LED-001", new BigDecimal("350.00"), new BigDecimal("2.50"));
        walletAdapter.holdFunds(customer.id(), payment.id(), new BigDecimal("352.50"));

        assertEquals(0, new BigDecimal("147.50").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, new BigDecimal("352.50").compareTo(walletAdapter.getHeldBalance(customerWallet.id())));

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
        PaymentRecord p1 = initPayment("PL-CONC-001", new BigDecimal("350.00"), new BigDecimal("2.50"));
        PaymentRecord p2 = initPayment("PL-CONC-002", new BigDecimal("350.00"), new BigDecimal("2.50"));

        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<?> t1 = pool.submit(() -> {
                await(gate);
                try {
                    walletAdapter.holdFunds(customer.id(), p1.id(), new BigDecimal("352.50"));
                    succeeded.incrementAndGet();
                } catch (IllegalStateException ex) {
                    rejected.incrementAndGet();
                }
            });
            Future<?> t2 = pool.submit(() -> {
                await(gate);
                try {
                    walletAdapter.holdFunds(customer.id(), p2.id(), new BigDecimal("352.50"));
                    succeeded.incrementAndGet();
                } catch (IllegalStateException ex) {
                    rejected.incrementAndGet();
                }
            });
            gate.countDown();
            t1.get();
            t2.get();
        }

        assertEquals(1, succeeded.get());
        assertEquals(1, rejected.get());
        assertEquals(0, new BigDecimal("47.50").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, new BigDecimal("352.50").compareTo(walletAdapter.getHeldBalance(customerWallet.id())));
    }

    @Test
    void holdReleaseShouldBeIdempotentWhenCalledMultipleTimes() {
        walletAdapter.topUp(customer.id(), null, "CARD", new BigDecimal("500.00"));
        PaymentRecord payment = initPayment("PL-REL-001", new BigDecimal("200.00"), new BigDecimal("2.50"));
        walletAdapter.holdFunds(customer.id(), payment.id(), new BigDecimal("202.50"));

        walletAdapter.releaseHold(payment.id());
        walletAdapter.releaseHold(payment.id());

        assertEquals(0, new BigDecimal("500.00").compareTo(walletAdapter.getAvailableBalance(customerWallet.id())));
        assertEquals(0, BigDecimal.ZERO.compareTo(walletAdapter.getHeldBalance(customerWallet.id())));
        assertEquals(5, walletAdapter.getLedgerHistory(customerWallet.id()).size());
    }

    @Test
    void duePaymentReferencesShouldIncludeOnlyExpiredUnknownRequests() {
        PaymentRecord initiated = initPayment("PL-RETRY-001", new BigDecimal("100.00"), new BigDecimal("2.50"));
        PaymentRecord unknown = new PaymentRecord(
                initiated.id(), initiated.reference(), initiated.userId(), initiated.agentId(),
                initiated.billerId(), initiated.serviceCode(), initiated.accountRef(), initiated.billNumber(),
                initiated.billAmount(), initiated.feeAmount(), initiated.totalAmount(), "UNKNOWN", null,
                initiated.version(), initiated.createdAt(), Instant.now());
        paymentAdapter.savePaymentTransitionAndOutbox(
                unknown, "SENT_TO_BILLER", "Biller status unknown", "PaymentStatusUnknown", "{}");
        paymentAdapter.logBillerRequest(new BillerRequestRecord(
                null, initiated.id(), "OUTBOUND_QUERY", "{}", "UNKNOWN", 1, Instant.now().minusSeconds(1)));

        assertEquals(List.of(initiated.reference()), paymentAdapter.findDuePaymentReferences(Instant.now(), 10));
        assertTrue(paymentAdapter.findDuePaymentReferences(Instant.now().minusSeconds(60), 10).isEmpty());
    }

    @Test
    void optimisticLockingStateHistoryOutboxAndCompositeIdempotencyShouldWorkAtomically() {
        PaymentRecord initiated = initPayment("PL-PAY-001", new BigDecimal("100.00"), new BigDecimal("2.50"));

        // Composite PK idempotency key (user_id, key)
        paymentAdapter.saveIdempotencyKey(new IdempotencyKeyRecord(
                customer.id(), "idem-key-1", initiated.id(), "hash-xyz", "{\"state\":\"INITIATED\"}"));
        Optional<IdempotencyKeyRecord> loadedKey = paymentAdapter.findIdempotencyKey(customer.id(), "idem-key-1");
        assertTrue(loadedKey.isPresent());
        assertEquals(initiated.id(), loadedKey.get().paymentId());
        assertFalse(paymentAdapter.findIdempotencyKey(agent.id(), "idem-key-1").isPresent());

        // Transition + Outbox event saved in same transaction
        PaymentRecord completed = new PaymentRecord(
                initiated.id(), initiated.reference(), initiated.userId(), initiated.agentId(),
                initiated.billerId(), initiated.serviceCode(), initiated.accountRef(),
                initiated.billNumber(), initiated.billAmount(),
                initiated.feeAmount(), initiated.totalAmount(), "COMPLETED", null,
                initiated.version(), initiated.createdAt(), Instant.now());

        PaymentRecord savedCompleted = paymentAdapter.savePaymentTransitionAndOutbox(
                completed, "INITIATED", "Confirmed", "PaymentCompleted", "{\"paymentId\":1}");

        List<PaymentStateHistoryRecord> history = paymentAdapter.getStateHistory(initiated.id());
        assertEquals(2, history.size());
        assertEquals("COMPLETED", history.get(1).toState());

        List<OutboxEventRecord> unpublished = paymentAdapter.findUnpublishedOutboxEvents(10);
        assertEquals(1, unpublished.size());
        paymentAdapter.markOutboxEventPublished(unpublished.get(0).id());
        assertTrue(paymentAdapter.findUnpublishedOutboxEvents(10).isEmpty());

        // Stale @Version write must fail with OptimisticLockingFailureException
        PaymentRecord stale = new PaymentRecord(
                initiated.id(), initiated.reference(), initiated.userId(), initiated.agentId(),
                initiated.billerId(), initiated.serviceCode(), initiated.accountRef(),
                initiated.billNumber(), initiated.billAmount(),
                initiated.feeAmount(), initiated.totalAmount(), "FAILED", "Timeout",
                initiated.version(), initiated.createdAt(), Instant.now());

        assertThrows(OptimisticLockingFailureException.class, () -> paymentRepo.save(stale));
        assertTrue(savedCompleted.version() > initiated.version());
    }

    @Test
    void catalogFeesAndPromotionsShouldPersistAcrossModuleSchemas() {
        catalogAndFeesAdapter.saveBillerInputField(new BillerInputFieldRecord(
                null, electroBiller.id(), "meter_number", "Meter Number", "^[0-9]{8}$", true));
        assertEquals(1, catalogAndFeesAdapter.getBillerInputFields(electroBiller.id()).size());

        FeeRuleRecord rule = catalogAndFeesAdapter.saveFeeRule(new FeeRuleRecord(
                null, electroBiller.id(), "TIERED", BigDecimal.ZERO, new BigDecimal("2.00")));
        catalogAndFeesAdapter.saveFeeTier(new FeeTierRecord(
                null, rule.id(), new BigDecimal("200.00"), new BigDecimal("2.00")));
        catalogAndFeesAdapter.saveFeeTier(new FeeTierRecord(
                null, rule.id(), new BigDecimal("10000.00"), new BigDecimal("4.00")));

        assertEquals(2, catalogAndFeesAdapter.getFeeTiers(rule.id()).size());

        LocalDate today = LocalDate.of(2026, 12, 16);
        catalogAndFeesAdapter.savePromotion(new PromotionRecord(
                null, electroBiller.id(), today.minusDays(1), today.plusDays(1)));
        assertTrue(catalogAndFeesAdapter.findActivePromotion(electroBiller.id(), today).isPresent());
        assertFalse(catalogAndFeesAdapter.findActivePromotion(electroBiller.id(), today.plusDays(5)).isPresent());

        catalogAndFeesAdapter.upsertSetting("daily_limit.basic", "6000.00");
        assertEquals("6000.00", catalogAndFeesAdapter.getSetting("daily_limit.basic").orElseThrow());
    }

    @Test
    void notificationsDeduplicationSnapshotsMonotonicVersioningAndAuditLogsShouldWork() {
        PaymentRecord payment = initPayment("PL-NOTIF-01", new BigDecimal("350.00"), new BigDecimal("2.50"));

        // Notification deduplication by (event_id, channel)
        NotificationTemplateRecord tpl = notifAndReconAdapter.saveTemplate(
                new NotificationTemplateRecord(null, "PAYMENT_OK", "SMS", "Paid {ref}"));
        NotificationRecord first = notifAndReconAdapter.createNotificationIfNotExists(
                new NotificationRecord(null, customer.id(), payment.id(), tpl.id(), "evt-100", "SMS", "PENDING", 0,
                        null, "Payment PL-100 is completed"));
        NotificationRecord duplicate = notifAndReconAdapter.createNotificationIfNotExists(
                new NotificationRecord(null, customer.id(), payment.id(), tpl.id(), "evt-100", "SMS", "PENDING", 0,
                        null, "Payment PL-100 is completed"));
        assertEquals(first.id(), duplicate.id());

        // Reconciliation payment_snapshots ignores older/duplicate versions (ADR-003)
        PaymentSnapshotRecord v2 = notifAndReconAdapter.upsertPaymentSnapshotIfNewer(
                new PaymentSnapshotRecord(payment.id(), 2, "PL-SNAP-01", electroBiller.id(),
                        new BigDecimal("352.50"), "COMPLETED", Instant.now()));
        assertEquals("COMPLETED", v2.state());

        PaymentSnapshotRecord staleV1 = notifAndReconAdapter.upsertPaymentSnapshotIfNewer(
                new PaymentSnapshotRecord(payment.id(), 1, "PL-SNAP-01", electroBiller.id(),
                        new BigDecimal("352.50"), "SENT_TO_BILLER", Instant.now()));
        assertEquals(2, staleV1.version());
        assertEquals("COMPLETED", staleV1.state());

        // Settlement file + reconciliation differences
        SettlementFileRecord file = notifAndReconAdapter.saveSettlementFile(
                new SettlementFileRecord(null, electroBiller.id(), LocalDate.now(), "electro-2026-12-16.csv", "PARSED"));
        notifAndReconAdapter.saveSettlementRecord(
                new SettlementRecord(null, file.id(), "PL-SNAP-01", new BigDecimal("352.50"), "PAID"));
        notifAndReconAdapter.saveReconciliationDifference(
                new ReconciliationDifferenceRecord(null, file.id(), payment.id(), null, "STATUS_MISMATCH", "OPEN"));
        assertEquals(1, notifAndReconAdapter.getReconciliationDifferences(file.id()).size());

        // Fraud event + Audit log
        notifAndReconAdapter.recordFraudEvent(
                new FraudEventRecord(null, customer.id(), payment.id(), "VELOCITY_CHECK", "PASSED", Instant.now()));
        assertEquals(1, notifAndReconAdapter.getUserFraudEvents(customer.id()).size());

        AuditLogRecord audit = notifAndReconAdapter.writeAuditLog(
                customer.id(), "HOLD_FUNDS", "PAYMENT", payment.id(), "0.00", "352.50", "Customer payment");
        assertEquals(1, notifAndReconAdapter.getAuditLogs("PAYMENT", payment.id()).size());
        assertEquals("HOLD_FUNDS", audit.action());
    }

    private void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}