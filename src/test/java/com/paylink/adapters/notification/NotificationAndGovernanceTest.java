package com.paylink.adapters.notification;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.paylink.adapters.persistence.GovernancePersistenceAdapter;
import com.paylink.adapters.persistence.entity.AuditLogRecord;
import com.paylink.adapters.persistence.entity.PromotionRecord;
import com.paylink.adapters.persistence.repository.AppSettingJdbcRepository;
import com.paylink.adapters.persistence.repository.AuditLogJdbcRepository;
import com.paylink.adapters.persistence.repository.FeeRuleJdbcRepository;
import com.paylink.adapters.persistence.repository.FeeTierJdbcRepository;
import com.paylink.adapters.persistence.repository.FraudEventJdbcRepository;
import com.paylink.adapters.persistence.repository.NotificationJdbcRepository;
import com.paylink.adapters.persistence.repository.PromotionJdbcRepository;
import com.paylink.adapters.persistence.repository.ReconciliationDifferenceJdbcRepository;
import com.paylink.adapters.persistence.repository.RefundRequestJdbcRepository;
import com.paylink.adapters.persistence.repository.SettlementFileJdbcRepository;
import com.paylink.adapters.persistence.repository.SettlementRecordJdbcRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

class NotificationAndGovernanceTest {

    @Test
    void smsProviderAdapterShouldPropagateExceptionWhenGatewayIsDownForRetryHandling() {
        // Hard Case #5: SMS provider is down -> throws exception so retry worker retries 3x
        SmsProviderAdapter adapter = new SmsProviderAdapter("http://mock-sms", false);
        RestClient.Builder builder = RestClient.builder().baseUrl("http://mock-sms");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(adapter, "restClient", builder.build());

        server.expect(requestTo("http://mock-sms/sms/send"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withServerError());

        assertThrows(RestClientException.class, () -> adapter.send("01012345678", "Payment confirmed"));
        server.verify();
    }

    @Test
    void smsProviderAdapterShouldSucceedWhenGatewayHealthyOrMocked() {
        SmsProviderAdapter mockAdapter = new SmsProviderAdapter("http://mock-sms", true);
        assertDoesNotThrow(() -> mockAdapter.send("01012345678", "Receipt"));

        SmsProviderAdapter liveAdapter = new SmsProviderAdapter("http://mock-sms", false);
        RestClient.Builder builder = RestClient.builder().baseUrl("http://mock-sms");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(liveAdapter, "restClient", builder.build());

        server.expect(requestTo("http://mock-sms/sms/send"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess());

        assertDoesNotThrow(() -> liveAdapter.send("01012345678", "Receipt"));
        server.verify();
    }

    @Test
    void governancePersistenceAdapterShouldQueryPromotionsAndRecordCompleteAuditLogs() {
        PromotionJdbcRepository promoRepo = mock(PromotionJdbcRepository.class);
        AuditLogJdbcRepository auditRepo = mock(AuditLogJdbcRepository.class);

        GovernancePersistenceAdapter adapter = new GovernancePersistenceAdapter(
                mock(FeeRuleJdbcRepository.class),
                mock(FeeTierJdbcRepository.class),
                promoRepo,
                mock(AppSettingJdbcRepository.class),
                mock(FraudEventJdbcRepository.class),
                mock(NotificationJdbcRepository.class),
                mock(SettlementFileJdbcRepository.class),
                mock(SettlementRecordJdbcRepository.class),
                mock(ReconciliationDifferenceJdbcRepository.class),
                auditRepo,
                mock(RefundRequestJdbcRepository.class));

        LocalDate today = LocalDate.of(2026, 12, 15);
        PromotionRecord activePromo = new PromotionRecord(1L, 10L, today.minusDays(2), today.plusDays(2));
        when(promoRepo.findActivePromotion(10L, today)).thenReturn(Optional.of(activePromo));

        Optional<PromotionRecord> found = adapter.findActivePromotion(10L, today);
        assertTrue(found.isPresent());
        assertEquals(10L, found.get().billerId());

        // FR-25 & Auditability NFR: must capture actorId (who), timestamp (when), and reason (why)
        adapter.writeAuditLog(99L, "UPDATE_SETTING", "APP_SETTING", null, "5000", "30000", "Limit increase");

        ArgumentCaptor<AuditLogRecord> captor = ArgumentCaptor.forClass(AuditLogRecord.class);
        verify(auditRepo).save(captor.capture());
        AuditLogRecord saved = captor.getValue();
        assertEquals(99L, saved.actorId());
        assertEquals("UPDATE_SETTING", saved.action());
        assertEquals("5000", saved.oldValue());
        assertEquals("30000", saved.newValue());
        assertEquals("Limit increase", saved.reason());
    }
}
