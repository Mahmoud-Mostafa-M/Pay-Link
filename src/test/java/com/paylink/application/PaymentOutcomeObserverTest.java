package com.paylink.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.entity.NotificationRecord;
import com.paylink.application.notification.NotificationChannelPort;
import com.paylink.application.notification.PaymentOutcomeEvent;
import com.paylink.application.notification.PaymentOutcomeObserver;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class PaymentOutcomeObserverTest {
    private final NotificationAndReconciliationPersistenceAdapter persistence =
            mock(NotificationAndReconciliationPersistenceAdapter.class);
    private final NotificationChannelPort sms = mock(NotificationChannelPort.class);
    private final NotificationChannelPort push = mock(NotificationChannelPort.class);

    @Test
    void shouldPersistAndDeliverPaymentOutcomeToBothChannels() {
        when(sms.channel()).thenReturn("SMS");
        when(push.channel()).thenReturn("PUSH");
        AtomicLong ids = new AtomicLong();
        when(persistence.createNotificationIfNotExists(any())).thenAnswer(invocation ->
                withId(invocation.getArgument(0), ids.incrementAndGet()));
        when(persistence.updateNotification(any())).thenAnswer(invocation -> invocation.getArgument(0));

        PaymentOutcomeObserver observer = new PaymentOutcomeObserver(persistence, List.of(sms, push));
        observer.onPaymentOutcome(new PaymentOutcomeEvent(30L, 7L, "PL-30", "102.50", "COMPLETED", null));

        verify(sms).send("7", "Payment PL-30 for EGP 102.50 is COMPLETED.");
        verify(push).send("7", "Payment PL-30 for EGP 102.50 is COMPLETED.");
        verify(persistence, org.mockito.Mockito.times(2)).updateNotification(any());
    }

    @Test
    void shouldRetryFailuresThreeTimesThenMarkUndelivered() {
        when(sms.channel()).thenReturn("SMS");
        when(push.channel()).thenReturn("PUSH");
        doThrow(new IllegalStateException("gateway down")).when(sms).send(any(), any());
        AtomicLong ids = new AtomicLong();
        List<NotificationRecord> rows = new ArrayList<>();
        when(persistence.createNotificationIfNotExists(any())).thenAnswer(invocation -> {
            NotificationRecord row = withId(invocation.getArgument(0), ids.incrementAndGet());
            rows.add(row);
            return row;
        });
        when(persistence.updateNotification(any())).thenAnswer(invocation -> {
            NotificationRecord updated = invocation.getArgument(0);
            rows.removeIf(row -> row.id().equals(updated.id()));
            rows.add(updated);
            return updated;
        });
        when(persistence.findRetryableNotifications(anyInt())).thenAnswer(invocation -> rows.stream()
                .filter(row -> "PENDING".equals(row.status()) && row.attempts() < 3)
                .toList());

        PaymentOutcomeObserver observer = new PaymentOutcomeObserver(persistence, List.of(sms, push));
        observer.onPaymentOutcome(new PaymentOutcomeEvent(31L, 7L, "PL-31", "102.50", "FAILED", "declined"));
        observer.retryPendingNotifications();
        observer.retryPendingNotifications();

        NotificationRecord undelivered = rows.stream().filter(row -> "SMS".equals(row.channel())).findFirst().orElseThrow();
        assertEquals("UNDELIVERED", undelivered.status());
        assertEquals(3, undelivered.attempts());
        assertEquals("gateway down", undelivered.lastError());
        verify(sms, org.mockito.Mockito.times(3))
            .send("7", "Payment PL-31 for EGP 102.50 is FAILED: declined");
        verify(push).send("7", "Payment PL-31 for EGP 102.50 is FAILED: declined");
    }

    private NotificationRecord withId(NotificationRecord record, long id) {
        return new NotificationRecord(id, record.userId(), record.paymentId(), record.templateId(), record.eventId(),
                record.channel(), record.status(), record.attempts(), record.lastError(), record.payload());
    }
}
