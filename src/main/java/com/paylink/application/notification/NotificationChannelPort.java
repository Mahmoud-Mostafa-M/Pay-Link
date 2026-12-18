package com.paylink.application.notification;

/** Outbound port for a notification channel such as SMS or push. */
public interface NotificationChannelPort {
    String channel();

    void send(String recipientId, String message);
}
