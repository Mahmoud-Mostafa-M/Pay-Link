package com.paylink.adapters.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SystemAccountWalletApiIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

        @Autowired
        private PaymentPersistenceAdapter paymentAdapter;

    private final ObjectMapper objectMapper = new ObjectMapper();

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
    }

    @Test
    void healthEndpointShouldReturnUp() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));
    }

    @Test
    void registerGetAndVerifyAccountFlowShouldSucceed() throws Exception {
        String registerPayload = "{\"name\":\"Sara\",\"phone\":\"01012345678\",\"role\":\"CUSTOMER\"}";

        MvcResult result = mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Sara"))
                .andExpect(jsonPath("$.phone").value("01012345678"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.verificationLevel").value("BASIC"))
                .andExpect(jsonPath("$.hasWallet").value(true))
                .andExpect(jsonPath("$.blocked").value(false))
                .andReturn();

        JsonNode created = objectMapper.readTree(result.getResponse().getContentAsString());
        long userId = created.get("id").asLong();

        mockMvc.perform(get("/api/accounts/" + userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.verificationLevel").value("BASIC"));

        mockMvc.perform(post("/api/accounts/" + userId + "/verify")
                        .header("X-Actor-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"KYC approved\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationLevel").value("VERIFIED"));

        // Duplicate phone returns 409 Conflict
        mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isConflict());
    }

    @Test
    void walletTopUpBalanceAndTransactionsShouldSucceed() throws Exception {
        String registerPayload = "{\"name\":\"Omar\",\"phone\":\"01099998888\",\"role\":\"CUSTOMER\"}";
        MvcResult result = mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andReturn();

        long userId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        // Initial balance is 0.00
        mockMvc.perform(get("/api/accounts/" + userId + "/wallet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value("0.00"))
                .andExpect(jsonPath("$.held").value("0.00"));

        // Top up 250.50 via CARD
        mockMvc.perform(post("/api/accounts/" + userId + "/topup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"250.50\",\"method\":\"CARD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value("250.50"))
                .andExpect(jsonPath("$.held").value("0.00"));

        // Transactions returns 1 entry newest first
        mockMvc.perform(get("/api/accounts/" + userId + "/transactions?page=0&size=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].entryType").value("TOPUP"))
                .andExpect(jsonPath("$[0].bucket").value("AVAILABLE"))
                .andExpect(jsonPath("$[0].amount").value("250.50"));

        // Negative top-up returns 400
        mockMvc.perform(post("/api/accounts/" + userId + "/topup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"-10.00\",\"method\":\"CARD\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownAccountShouldReturnNotFound() throws Exception {
        mockMvc.perform(get("/api/accounts/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());

        mockMvc.perform(get("/api/accounts/99999/wallet"))
                .andExpect(status().isNotFound());
    }

    @Test
    void duplicatePaymentRequestReturnsOriginalPaymentAndChargesOnlyOnce() throws Exception {
        long userId = registerCustomer("Duplicate Payment", "01055550001");
        topUp(userId, "200.00");
        long billerId = insertBiller("ELECTRO", "ElectroCo", "ELECTRICITY");
        String request = paymentPayload(userId, "ELECTRO", "100.00");

        MvcResult first = mockMvc.perform(post("/api/payments")
                        .header("Idempotency-Key", "same-payment-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("FUNDS_HELD"))
                .andReturn();
        String reference = objectMapper.readTree(first.getResponse().getContentAsString())
                .get("reference").asText();

        mockMvc.perform(post("/api/payments")
                        .header("Idempotency-Key", "same-payment-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(reference))
                .andExpect(jsonPath("$.state").value("FUNDS_HELD"));

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments.payments WHERE user_id=?", Integer.class, userId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM accounts.holds h JOIN payments.payments p ON p.id=h.payment_id "
                        + "WHERE p.user_id=? AND h.status='ACTIVE'", Integer.class, userId));
        mockMvc.perform(get("/api/accounts/" + userId + "/wallet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.held").value("102.50"))
                .andExpect(jsonPath("$.available").value("97.50"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM catalog.billers WHERE id=?", Integer.class, billerId));
    }

    @Test
    void simultaneousPaymentsWithFundsForOneRejectExactlyOneWithoutNegativeBalance() throws Exception {
        long userId = registerCustomer("Concurrent Payment", "01055550002");
        topUp(userId, "102.50");
        insertBiller("ELECTRO", "ElectroCo", "ELECTRICITY");
        String body = paymentPayload(userId, "ELECTRO", "100.00");
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> first = pool.submit(() -> {
                start.await();
                return mockMvc.perform(post("/api/payments")
                                .header("Idempotency-Key", "concurrent-one")
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn();
            });
            Future<MvcResult> second = pool.submit(() -> {
                start.await();
                return mockMvc.perform(post("/api/payments")
                                .header("Idempotency-Key", "concurrent-two")
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn();
            });
            start.countDown();
            JsonNode resultOne = objectMapper.readTree(first.get().getResponse().getContentAsString());
            JsonNode resultTwo = objectMapper.readTree(second.get().getResponse().getContentAsString());
            int held = ("FUNDS_HELD".equals(resultOne.get("state").asText()) ? 1 : 0)
                    + ("FUNDS_HELD".equals(resultTwo.get("state").asText()) ? 1 : 0);
            int rejected = ("REJECTED".equals(resultOne.get("state").asText()) ? 1 : 0)
                    + ("REJECTED".equals(resultTwo.get("state").asText()) ? 1 : 0);
            assertEquals(1, held);
            assertEquals(1, rejected);
        }

        mockMvc.perform(get("/api/accounts/" + userId + "/wallet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value("0.00"))
                .andExpect(jsonPath("$.held").value("102.50"));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments.payments WHERE user_id=? AND state='REJECTED'",
                Integer.class, userId));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM accounts.ledger_entries e JOIN accounts.wallets w ON w.id=e.wallet_id "
                        + "WHERE w.user_id=? AND e.bucket='AVAILABLE' AND e.entry_type='HOLD' "
                        + "AND (SELECT COALESCE(SUM(amount),0) FROM accounts.ledger_entries x "
                        + "WHERE x.wallet_id=e.wallet_id AND x.bucket='AVAILABLE') < 0",
                Integer.class, userId));
    }

    @Test
    void simultaneousDuplicateRequestsWithSameKeyCreateExactlyOnePayment() throws Exception {
        long userId = registerCustomer("Duplicate Race", "01055550004");
        topUp(userId, "200.00");
        insertBiller("ELECTRO", "ElectroCo", "ELECTRICITY");
        String body = paymentPayload(userId, "ELECTRO", "100.00");
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<MvcResult> first = pool.submit(() -> {
                start.await();
                return mockMvc.perform(post("/api/payments")
                                .header("Idempotency-Key", "same-concurrent-key")
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn();
            });
            Future<MvcResult> second = pool.submit(() -> {
                start.await();
                return mockMvc.perform(post("/api/payments")
                                .header("Idempotency-Key", "same-concurrent-key")
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn();
            });
            start.countDown();
            JsonNode resultOne = objectMapper.readTree(first.get().getResponse().getContentAsString());
            JsonNode resultTwo = objectMapper.readTree(second.get().getResponse().getContentAsString());
            assertEquals(resultOne.get("reference").asText(), resultTwo.get("reference").asText());
            assertEquals("FUNDS_HELD", resultOne.get("state").asText());
            assertEquals("FUNDS_HELD", resultTwo.get("state").asText());
        }

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments.payments WHERE user_id=?", Integer.class, userId));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM payments.idempotency_keys WHERE user_id=? AND key='same-concurrent-key'",
                Integer.class, userId));
        mockMvc.perform(get("/api/accounts/" + userId + "/wallet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value("97.50"))
                .andExpect(jsonPath("$.held").value("102.50"));
    }

    @Test
    void duplicateTopUpNetSuccessCallbackDoesNotSettleWalletTwice() throws Exception {
        long userId = registerCustomer("Callback Customer", "01055550003");
        topUp(userId, "100.00");
        insertBiller("TOPUPNET", "TopUpNet", "MOBILE_TOPUP");
        MvcResult created = mockMvc.perform(post("/api/payments")
                        .header("Idempotency-Key", "topup-callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(userId, "TOPUPNET", "50.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("FUNDS_HELD"))
                .andReturn();
        String reference = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("reference").asText();
        PaymentRecord held = paymentAdapter.findByReference(reference).orElseThrow();
        PaymentRecord sent = new PaymentRecord(
                held.id(), held.reference(), held.userId(), held.agentId(), held.billerId(), held.serviceCode(),
                held.accountRef(), held.billNumber(), held.billAmount(), held.feeAmount(), held.totalAmount(),
                "SENT_TO_BILLER", null, held.version(), held.createdAt(), Instant.now());
        paymentAdapter.savePaymentTransitionAndOutbox(
                sent, "FUNDS_HELD", "Sent to TopUpNet", "PaymentSentToBiller", "{}");

        mockMvc.perform(post("/api/callbacks/topupnet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reference\":\"" + reference + "\",\"status\":\"success\"}"))
                .andExpect(status().isOk());
        int ledgerEntriesAfterFirstCallback = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM accounts.ledger_entries WHERE payment_id=?", Integer.class, held.id());
        mockMvc.perform(post("/api/callbacks/topupnet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reference\":\"" + reference + "\",\"status\":\"success\"}"))
                .andExpect(status().isOk());

        assertEquals("COMPLETED", paymentAdapter.findByReference(reference).orElseThrow().state());
        assertEquals(ledgerEntriesAfterFirstCallback, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM accounts.ledger_entries WHERE payment_id=?", Integer.class, held.id()));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM integrations.biller_requests WHERE payment_id=? "
                        + "AND direction='CALLBACK_IN' AND status='DUPLICATE_IGNORED'",
                Integer.class, held.id()));
    }

    private long registerCustomer(String name, String phone) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"phone\":\"" + phone
                                + "\",\"role\":\"CUSTOMER\"}"))
                .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private void topUp(long userId, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/" + userId + "/topup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":\"" + amount + "\",\"method\":\"CARD\"}"))
                .andExpect(status().isOk());
    }

    private long insertBiller(String code, String name, String service) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO catalog.billers(code,name,service_type,protocol,min_amount,max_amount,active) "
                        + "VALUES (?,?,?,'REST',1.00,10000.00,TRUE) RETURNING id",
                Long.class, code, name, service);
    }

    private String paymentPayload(long userId, String billerCode, String amount) {
        return "{\"userId\":" + userId + ",\"billerCode\":\"" + billerCode
                + "\",\"serviceCode\":\"" + ("TOPUPNET".equals(billerCode) ? "MOBILE_TOPUP" : "ELECTRICITY")
                + "\",\"accountRef\":\"01055551234\",\"billNumber\":\"BILL-1\",\"amount\":\""
                + amount + "\"}";
    }
}
