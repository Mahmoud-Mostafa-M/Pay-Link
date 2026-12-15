package com.paylink.adapters.notification;

/**
 * Outbound port for sending customer notifications across channels (SMS, EMAIL, PUSH).
 */
public interface NotificationSenderPort {

    String channel();

    void send(String recipient, String message);
}
