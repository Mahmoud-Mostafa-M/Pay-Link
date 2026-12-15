package com.paylink.adapters.notification;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Outbound adapter for SMS gateway. Throws RuntimeException when provider is down
 * so the retry mechanism can attempt 3 retries before marking UNDELIVERED (Hard Case #5).
 */
@Component
public class SmsProviderAdapter implements NotificationSenderPort {

    private static final Logger log = LoggerFactory.getLogger(SmsProviderAdapter.class);
    private final RestClient restClient;
    private final boolean mockMode;

    public SmsProviderAdapter(
            @Value("${notifications.sms.base-url:http://localhost:8090}") String baseUrl,
            @Value("${notifications.sms.mock:true}") boolean mockMode) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
        this.mockMode = mockMode;
    }

    @Override
    public String channel() {
        return "SMS";
    }

    @Override
    public void send(String phoneNumber, String message) {
        if (mockMode) {
            log.info("[MOCK SMS] To: {} | Body: {}", phoneNumber, message);
            return;
        }
        restClient.post()
                .uri("/sms/send")
                .body(Map.of("to", phoneNumber, "text", message))
                .retrieve()
                .toBodilessEntity();
    }
}
