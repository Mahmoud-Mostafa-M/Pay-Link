package com.paylink.adapters.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockMultipartFile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AdminApiIT {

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
    void createBillerShouldPublishCatalogFieldsAndWriteAudit() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/billers")
                        .header("X-Actor-Id", 42)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"ELECTRO","name":"ElectroCo","services":[
                                  {"serviceCode":"ELECTRICITY","minAmount":"5.00","maxAmount":"10000.00",
                                   "feeType":"FIXED","fields":[
                                     {"fieldName":"meterNumber","label":"Meter number","required":true}]}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("ELECTRO"))
                .andExpect(jsonPath("$.services[0].serviceCode").value("ELECTRICITY"))
                .andReturn();

        JsonNode biller = objectMapper.readTree(result.getResponse().getContentAsString());
        long billerId = biller.get("id").asLong();

        mockMvc.perform(get("/api/billers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].services[0].fields[0].fieldName").value("meterNumber"));

        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit.audit_logs WHERE action='CREATE_BILLER' AND actor_id=42 AND entity_id=?",
                Integer.class,
                billerId);
        assertEquals(1, auditCount);
    }

    @Test
    void updateBillerAndServiceShouldDisableCustomerCatalogEntries() throws Exception {
        createBiller("ELECTRO", "ElectroCo");

        mockMvc.perform(put("/api/admin/billers/ELECTRO")
                        .header("X-Actor-Id", 7)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ElectroCo Utilities\",\"reason\":\"Provider rename\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("ElectroCo Utilities"));

        mockMvc.perform(put("/api/admin/billers/ELECTRO/services/ELECTRICITY")
                        .header("X-Actor-Id", 7)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false,\"reason\":\"Service outage\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/billers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$..[?(@.code == 'ELECTRO')]").doesNotExist());

        mockMvc.perform(get("/api/billers?includeInactive=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].active").value(false))
                .andExpect(jsonPath("$[0].name").value("ElectroCo Utilities"));

        Integer auditCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit.audit_logs WHERE entity_type='BILLER' AND entity_id=?",
                Integer.class,
                1L);
        assertEquals(3, auditCount);
    }

    @Test
    void addAndUpdateServiceShouldPersistBoundsAndFeeRule() throws Exception {
        createBiller("AQUACO", "AquaCo");

        mockMvc.perform(post("/api/admin/billers/AQUACO/services")
                        .header("X-Actor-Id", 8)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"serviceCode":"WATER","minAmount":"10.00","maxAmount":"8000.00",
                                 "feeType":"FIXED","fields":[
                                   {"fieldName":"accountNumber","label":"Account number","required":true}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceCode").value("WATER"))
                .andExpect(jsonPath("$.minAmount").value("10.00"))
                .andExpect(jsonPath("$.maxAmount").value("8000.00"));

        mockMvc.perform(put("/api/admin/billers/AQUACO/services/WATER")
                        .header("X-Actor-Id", 8)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxAmount\":\"9000.00\",\"reason\":\"Limit update\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxAmount").value("9000.00"));

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM catalog.biller_input_fields WHERE field_name='accountNumber'",
                Integer.class));
        assertEquals("9000.00", jdbcTemplate.queryForObject(
                "SELECT max_amount FROM catalog.billers WHERE code='AQUACO'", String.class));
        assertEquals(2, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit.audit_logs WHERE action IN "
                        + "('CREATE_BILLER_SERVICE','UPDATE_BILLER_SERVICE')",
                Integer.class));
    }

    @Test
    void configurePromotionShouldPersistWindowAndAudit() throws Exception {
        createBiller("ELECTRO", "ElectroCo");

        mockMvc.perform(put("/api/admin/promotions")
                        .header("X-Actor-Id", 11)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerCode\":\"ELECTRO\",\"startDate\":\"2026-12-01\","
                                + "\"endDate\":\"2026-12-31\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.billerCode").value("ELECTRO"))
                .andExpect(jsonPath("$.active").value(true));

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM fees.promotions WHERE start_date='2026-12-01' AND end_date='2026-12-31'",
                Integer.class));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit.audit_logs WHERE action='CONFIGURE_PROMOTION' AND actor_id=11",
                Integer.class));
    }

    @Test
    void settingsShouldUpdateDynamicallyAndBeAudited() throws Exception {
        mockMvc.perform(put("/api/admin/settings/daily_limit.basic")
                        .header("X-Actor-Id", 12)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"6500.00\",\"reason\":\"Annual limit review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.value").value("6500.00"));

        mockMvc.perform(get("/api/admin/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'daily_limit.basic')].value").value("6500.00"));

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit.audit_logs WHERE action='UPDATE_SETTING' AND actor_id=12 "
                        + "AND reason='Annual limit review'",
                Integer.class));
    }

    @Test
    void dailyTotalsAndAuditLogFiltersShouldReturnExpectedResults() throws Exception {
        createBiller("ELECTRO", "ElectroCo");

        mockMvc.perform(get("/api/admin/reports/daily-totals?date=2026-12-18"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentCount").value(0))
                .andExpect(jsonPath("$.paymentTotal").value("0.00"))
                .andExpect(jsonPath("$.feesEarned").value("0.00"));

        mockMvc.perform(get("/api/admin/audit-logs?entityType=BILLER&page=0&size=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("CREATE_BILLER"));

        mockMvc.perform(get("/api/admin/audit-logs?page=-1&size=10"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/admin/audit-logs?page=0&size=101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidAdminRequestsShouldBeRejected() throws Exception {
        mockMvc.perform(post("/api/admin/billers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Missing code\"}"))
                .andExpect(status().isBadRequest());

        createBiller("ELECTRO", "ElectroCo");
        mockMvc.perform(post("/api/admin/billers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ELECTRO\",\"name\":\"Duplicate\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/admin/promotions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billerCode\":\"ELECTRO\",\"startDate\":\"2026-12-31\","
                                + "\"endDate\":\"2026-12-01\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void settlementPaidForFailedPaymentShouldBeFlaggedForSupportReview() throws Exception {
        createBiller("ELECTRO", "ElectroCo");
        MvcResult account = mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Settlement Customer\",\"phone\":\"01044440001\","
                                + "\"role\":\"CUSTOMER\"}"))
                .andExpect(status().isCreated()).andReturn();
        long userId = objectMapper.readTree(account.getResponse().getContentAsString()).get("id").asLong();
        long billerId = jdbcTemplate.queryForObject(
                "SELECT id FROM catalog.billers WHERE code='ELECTRO'", Long.class);
        jdbcTemplate.update("INSERT INTO payments.payments(reference,user_id,biller_id,service_code,account_ref,"
                        + "bill_number,bill_amount,fee_amount,total_amount,state,failure_reason) "
                        + "VALUES ('PL-SETTLE-FAILED',?,?, 'ELECTRICITY','METER-1','BILL-1',100.00,2.50,"
                        + "102.50,'FAILED','Biller rejected payment')",
                userId, billerId);
        MockMultipartFile csv = new MockMultipartFile(
                "file", "settlement.csv", "text/csv", "reference,amount,status\nPL-SETTLE-FAILED,102.50,PAID\n"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/reconciliation/settlement-files")
                        .file(csv)
                        .param("billerCode", "ELECTRO")
                        .param("fileDate", "2026-12-18"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordsInFile").value(1))
                .andExpect(jsonPath("$.matched").value(0))
                .andExpect(jsonPath("$.differences[0].paymentReference").value("PL-SETTLE-FAILED"))
                .andExpect(jsonPath("$.differences[0].differenceType").value("STATUS_MISMATCH"))
                .andExpect(jsonPath("$.differences[0].reviewStatus").value("OPEN"));

        mockMvc.perform(get("/api/reconciliation/differences?reviewStatus=OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].paymentReference").value("PL-SETTLE-FAILED"))
                .andExpect(jsonPath("$[0].differenceType").value("STATUS_MISMATCH"));
    }

    private void createBiller(String code, String name) throws Exception {
        mockMvc.perform(post("/api/admin/billers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"name\":\"" + name + "\",\"services\":["
                                + "{\"serviceCode\":\"ELECTRICITY\",\"minAmount\":\"5.00\","
                                + "\"maxAmount\":\"10000.00\",\"feeType\":\"FIXED\"}]}"))
                .andExpect(status().isOk());
    }
}
