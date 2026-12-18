package com.paylink.adapters.notification;

import com.paylink.application.notification.NotificationChannelPort;
import org.springframework.stereotype.Component;

/** Local simulated push gateway adapter; replace with a provider-backed adapter in deployment. */
@Component
public class PushNotificationAdapter implements NotificationChannelPort {
    private static final System.Logger LOGGER = System.getLogger(PushNotificationAdapter.class.getName());

    @Override
    public String channel() {
        return "PUSH";
    }

    @Override
    public void send(String recipientId, String message) {
        LOGGER.log(System.Logger.Level.INFO, "Push notification queued for user {0}: {1}", recipientId, message);
    }
}
