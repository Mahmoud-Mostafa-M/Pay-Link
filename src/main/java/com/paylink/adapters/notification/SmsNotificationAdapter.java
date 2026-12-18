package com.paylink.adapters.notification;

import com.paylink.application.notification.NotificationChannelPort;
import org.springframework.stereotype.Component;

/** Local simulated SMS gateway adapter; replace with a provider-backed adapter in deployment. */
@Component
public class SmsNotificationAdapter implements NotificationChannelPort {
    private static final System.Logger LOGGER = System.getLogger(SmsNotificationAdapter.class.getName());

    @Override
    public String channel() {
        return "SMS";
    }

    @Override
    public void send(String recipientId, String message) {
        LOGGER.log(System.Logger.Level.INFO, "SMS queued for user {0}: {1}", recipientId, message);
    }
}
