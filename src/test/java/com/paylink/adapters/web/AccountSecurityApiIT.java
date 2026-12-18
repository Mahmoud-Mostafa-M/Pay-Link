package com.paylink.adapters.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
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
class AccountSecurityApiIT {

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
    void blockAndUnblockAccountShouldUpdateStateAndWriteAuditLogs() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mona\",\"phone\":\"01055556666\",\"role\":\"CUSTOMER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blocked").value(false))
                .andReturn();

        long userId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        // Block account with reason
        mockMvc.perform(post("/api/accounts/" + userId + "/block")
                        .header("X-Actor-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Suspicious velocity alert\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(true));

        mockMvc.perform(get("/api/accounts/" + userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(true));

        // Unblock account with reason
        mockMvc.perform(post("/api/accounts/" + userId + "/unblock")
                        .header("X-Actor-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Cleared by support review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(false));

        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit.audit_logs WHERE entity_type = 'ACCOUNT' AND entity_id = ?",
                Integer.class,
                userId);
        assertEquals(2, auditCount);
    }

    @Test
    void blockWithoutReasonShouldReturnBadRequest() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ali\",\"phone\":\"01077778888\",\"role\":\"CUSTOMER\"}"))
                .andExpect(status().isCreated())
                .andReturn();

        long userId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/accounts/" + userId + "/block")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void blockAndUnblockUnknownAccountShouldReturnNotFound() throws Exception {
        mockMvc.perform(post("/api/accounts/99999/block")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Fraud check\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/accounts/99999/unblock")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Restore\"}"))
                .andExpect(status().isNotFound());
    }
}
