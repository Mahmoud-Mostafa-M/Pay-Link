package com.paylink.adapters.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Outbound adapter for Email notifications.
 */
@Component
public class EmailNotificationAdapter implements NotificationSenderPort {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationAdapter.class);

    @Override
    public String channel() {
        return "EMAIL";
    }

    @Override
    public void send(String emailAddress, String message) {
        log.info("[EMAIL] To: {} | Body: {}", emailAddress, message);
    }
}
