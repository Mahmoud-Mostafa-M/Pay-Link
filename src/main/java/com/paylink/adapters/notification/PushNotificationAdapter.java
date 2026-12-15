package com.paylink.adapters.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Outbound adapter for mobile Push notifications.
 */
@Component
public class PushNotificationAdapter implements NotificationSenderPort {

    private static final Logger log = LoggerFactory.getLogger(PushNotificationAdapter.class);

    @Override
    public String channel() {
        return "PUSH";
    }

    @Override
    public void send(String userIdOrToken, String message) {
        log.info("[PUSH] Target: {} | Body: {}", userIdOrToken, message);
    }
}
