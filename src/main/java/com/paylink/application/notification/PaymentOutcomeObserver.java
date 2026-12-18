package com.paylink.application.notification;

import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.entity.NotificationRecord;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Observer that persists payment outcome events and delivers SMS/push notifications. */
@Component
public class PaymentOutcomeObserver {
    private static final int MAX_ATTEMPTS = 3;
    private final NotificationAndReconciliationPersistenceAdapter persistence;
    private final Map<String, NotificationChannelPort> channels;

    public PaymentOutcomeObserver(
            NotificationAndReconciliationPersistenceAdapter persistence,
            List<NotificationChannelPort> channels) {
        this.persistence = persistence;
        this.channels = channels.stream().collect(Collectors.toUnmodifiableMap(
                channel -> channel.channel().toUpperCase(), Function.identity()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPaymentOutcome(PaymentOutcomeEvent event) {
        String eventId = "payment:" + event.paymentId() + ":" + event.state();
        for (String channelName : List.of("SMS", "PUSH")) {
            NotificationRecord pending = persistence.createNotificationIfNotExists(new NotificationRecord(
                    null, event.userId(), event.paymentId(), null, eventId, channelName,
                    "PENDING", 0, null, event.payload()));
            if (!"DELIVERED".equals(pending.status()) && pending.attempts() < MAX_ATTEMPTS) {
                deliver(pending);
            }
        }
    }

        @Scheduled(
            fixedDelayString = "${paylink.notifications.retry-poll-ms:30000}",
            initialDelayString = "${paylink.notifications.retry-initial-delay-ms:30000}")
    public void retryPendingNotifications() {
        persistence.findRetryableNotifications(MAX_ATTEMPTS).forEach(this::deliver);
    }

    private void deliver(NotificationRecord notification) {
        NotificationChannelPort channel = channels.get(notification.channel().toUpperCase());
        int attempts = notification.attempts() + 1;
        String status;
        String error = null;
        try {
            if (channel == null) {
                throw new IllegalStateException("No notification adapter for " + notification.channel());
            }
            channel.send(String.valueOf(notification.userId()), notification.payload());
            status = "DELIVERED";
        } catch (RuntimeException ex) {
            status = attempts >= MAX_ATTEMPTS ? "UNDELIVERED" : "PENDING";
            error = ex.getMessage();
        }
        persistence.updateNotification(new NotificationRecord(
                notification.id(), notification.userId(), notification.paymentId(), notification.templateId(),
                notification.eventId(), notification.channel(), status, attempts, error, notification.payload()));
    }
}
