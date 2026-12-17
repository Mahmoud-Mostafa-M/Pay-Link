package com.paylink.adapters.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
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
}
