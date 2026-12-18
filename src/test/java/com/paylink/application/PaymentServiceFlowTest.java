package com.paylink.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.adapters.persistence.CatalogAndFeesPersistenceAdapter;
import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.adapters.persistence.WalletPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.HoldRecord;
import com.paylink.adapters.persistence.entity.NotificationRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.persistence.entity.UserRecord;
import com.paylink.adapters.persistence.entity.WalletRecord;
import com.paylink.adapters.web.dto.CreatePaymentRequest;
import com.paylink.application.fraud.FraudCheckChain;
import com.paylink.application.notification.NotificationChannelPort;
import com.paylink.application.notification.PaymentOutcomeEvent;
import com.paylink.application.notification.PaymentOutcomeObserver;
import com.paylink.application.port.out.BillerGatewayFactory;
import com.paylink.application.port.out.BillerGatewayPort;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentResult;
import com.paylink.fees.FeeStrategyFactory;
import com.paylink.fees.FixedFeeStrategy;
import com.paylink.fees.PercentageFeeStrategy;
import com.paylink.fees.TieredFeeStrategy;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class PaymentServiceFlowTest {
    private final CatalogAndFeesPersistenceAdapter catalog = mock(CatalogAndFeesPersistenceAdapter.class);
    private final WalletPersistenceAdapter wallet = mock(WalletPersistenceAdapter.class);
    private final PaymentPersistenceAdapter payments = mock(PaymentPersistenceAdapter.class);
    private final NotificationAndReconciliationPersistenceAdapter audit =
            mock(NotificationAndReconciliationPersistenceAdapter.class);
    private final FraudCheckChain fraud = mock(FraudCheckChain.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final BillerGatewayPort gateway = mock(BillerGatewayPort.class);
    private final AtomicReference<PaymentRecord> stored = new AtomicReference<>();
    private PaymentService service;

    @BeforeEach
    void setUp() {
        when(gateway.billerCode()).thenReturn("ELECTRO");
        when(catalog.findBillerByCode("ELECTRO")).thenReturn(Optional.of(biller()));
        when(catalog.findBillerById(1L)).thenReturn(Optional.of(biller()));
        when(catalog.findActivePromotion(anyLong(), any())).thenReturn(Optional.empty());
        when(catalog.findFeeRuleByBillerId(1L)).thenReturn(Optional.empty());
        when(catalog.getSetting(anyString())).thenReturn(Optional.empty());
        when(wallet.findUserById(5L)).thenReturn(Optional.of(user("ACTIVE", null)));
        when(wallet.findWalletByUserId(5L)).thenReturn(Optional.of(new WalletRecord(2L, 5L, "EGP")));
        when(wallet.getAvailableBalance(2L)).thenReturn(new BigDecimal("1000.00"));
        when(wallet.findSystemWallet()).thenReturn(Optional.of(new WalletRecord(9L, 1L, "EGP")));
        when(payments.findByIdempotencyKey(anyLong(), anyString())).thenReturn(Optional.empty());
        when(payments.sumDailyUserPayments(anyLong(), any())).thenReturn(BigDecimal.ZERO);
        when(payments.countRecentPayments(anyLong(), any())).thenReturn(0L);
        when(payments.savePaymentTransitionAndOutbox(any(), any(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    PaymentRecord input = invocation.getArgument(0);
                    PaymentRecord saved = input.id() == null ? copyWithId(input, 20L) : input;
                    stored.set(saved);
                    return saved;
                });
        when(payments.findByReference(anyString())).thenAnswer(invocation -> {
            PaymentRecord payment = stored.get();
            return payment != null && payment.reference().equals(invocation.getArgument(0))
                    ? Optional.of(payment) : Optional.empty();
        });
        when(wallet.tryHoldFunds(anyLong(), anyLong(), any())).thenReturn(Optional.of(
            new HoldRecord(1L, 2L, 20L, new BigDecimal("102.50"), "ACTIVE")));
        when(fraud.evaluate(any())).thenReturn(Optional.empty());
        service = new PaymentService(
                new BillerGatewayFactory(List.of(gateway)),
                new FeeStrategyFactory(List.of(
                        new FixedFeeStrategy(), new PercentageFeeStrategy(), new TieredFeeStrategy())),
                fraud, events, catalog, wallet, payments, audit);
    }

    @Test
    void createPaymentShouldHoldFundsAndConfirmSuccessfulBillerPayment() {
        when(gateway.pay(any())).thenReturn(outcome(BillerPaymentResult.Status.COMPLETED, null));
        var held = service.createPayment("idem-1", request("100.00"));
        assertEquals("FUNDS_HELD", held.state());
        assertEquals("102.50", held.totalAmount());

        var completed = service.confirmPayment(held.reference());
        assertEquals("COMPLETED", completed.state());
        verify(wallet).captureHold(20L, 9L, new BigDecimal("2.50"), null, BigDecimal.ZERO);
        verify(events).publishEvent(any(PaymentOutcomeEvent.class));
    }

    @Test
    void failedBillerPaymentShouldReleaseAndRefundHeldFunds() {
        String failureReason = "AquaCo error code 42: overpayment refused";
        when(gateway.pay(any())).thenReturn(outcome(BillerPaymentResult.Status.FAILED, failureReason));
        var held = service.createPayment("idem-2", request("100.00"));
        var refunded = service.confirmPayment(held.reference());
        assertEquals("REFUNDED", refunded.state());
        verify(wallet).releaseHold(20L);
        ArgumentCaptor<PaymentOutcomeEvent> event = ArgumentCaptor.forClass(PaymentOutcomeEvent.class);
        verify(events).publishEvent(event.capture());
        assertEquals("FAILED", event.getValue().state());
        assertEquals(failureReason, event.getValue().reason());
    }

    @Test
    void unknownBillerResultShouldKeepHoldAndSupportRetryResolution() {
        when(gateway.pay(any())).thenReturn(outcome(BillerPaymentResult.Status.UNKNOWN, "Timeout"));
        var held = service.createPayment("idem-3", request("100.00"));
        assertEquals("UNKNOWN", service.confirmPayment(held.reference()).state());
        verify(wallet, never()).releaseHold(anyLong());

        when(gateway.queryStatus(held.reference())).thenReturn(outcome(BillerPaymentResult.Status.COMPLETED, null));
        assertEquals("COMPLETED", service.retryQuery(held.reference()).state());
    }

    @Test
    void billerTimeoutExceptionShouldLeavePaymentUnknownAndNotifyProcessing() {
        when(gateway.pay(any())).thenThrow(new IllegalStateException("request timed out after 10 seconds"));

        var held = service.createPayment("idem-timeout", request("100.00"));
        var result = service.confirmPayment(held.reference());

        assertEquals("UNKNOWN", result.state());
        verify(wallet, never()).releaseHold(anyLong());
        ArgumentCaptor<PaymentOutcomeEvent> event = ArgumentCaptor.forClass(PaymentOutcomeEvent.class);
        verify(events).publishEvent(event.capture());
        assertEquals("UNKNOWN", event.getValue().state());
        assertEquals("Payment is still being processed", event.getValue().reason());
    }

    @Test
    void smsOutageMustNotFailCompletedPaymentAndEventuallyMarksSmsUndelivered() {
        when(gateway.pay(any())).thenReturn(outcome(BillerPaymentResult.Status.COMPLETED, null));
        NotificationAndReconciliationPersistenceAdapter notificationPersistence =
                mock(NotificationAndReconciliationPersistenceAdapter.class);
        NotificationChannelPort sms = mock(NotificationChannelPort.class);
        NotificationChannelPort push = mock(NotificationChannelPort.class);
        when(sms.channel()).thenReturn("SMS");
        when(push.channel()).thenReturn("PUSH");
        doThrow(new IllegalStateException("SMS provider offline")).when(sms).send(anyString(), anyString());
        AtomicReference<NotificationRecord> smsRecord = new AtomicReference<>();
        when(notificationPersistence.createNotificationIfNotExists(any())).thenAnswer(invocation -> {
            NotificationRecord record = invocation.getArgument(0);
            NotificationRecord persisted = new NotificationRecord(
                    "SMS".equals(record.channel()) ? 1L : 2L, record.userId(), record.paymentId(),
                    record.templateId(), record.eventId(), record.channel(), record.status(), record.attempts(),
                    record.lastError(), record.payload());
            if ("SMS".equals(persisted.channel())) {
                smsRecord.set(persisted);
            }
            return persisted;
        });
        when(notificationPersistence.updateNotification(any())).thenAnswer(invocation -> {
            NotificationRecord updated = invocation.getArgument(0);
            if ("SMS".equals(updated.channel())) {
                smsRecord.set(updated);
            }
            return updated;
        });
        when(notificationPersistence.findRetryableNotifications(anyInt())).thenAnswer(invocation -> {
            NotificationRecord pending = smsRecord.get();
            return pending != null && "PENDING".equals(pending.status()) ? List.of(pending) : List.of();
        });
        PaymentOutcomeObserver observer = new PaymentOutcomeObserver(notificationPersistence, List.of(sms, push));
        doAnswer(invocation -> {
            observer.onPaymentOutcome(invocation.getArgument(0));
            return null;
        }).when(events).publishEvent(any(PaymentOutcomeEvent.class));

        var held = service.createPayment("idem-sms-outage", request("100.00"));
        var completed = service.confirmPayment(held.reference());
        observer.retryPendingNotifications();
        observer.retryPendingNotifications();

        assertEquals("COMPLETED", completed.state());
        assertEquals("UNDELIVERED", smsRecord.get().status());
        assertEquals(3, smsRecord.get().attempts());
        assertEquals("SMS provider offline", smsRecord.get().lastError());
        verify(push).send("5", "Payment " + held.reference() + " for EGP 102.50 is COMPLETED.");
    }

    @Test
    void duplicateIdempotencyKeyReturnsPreviouslyPersistedPayment() {
        PaymentRecord previous = payment("FUNDS_HELD");
        when(payments.findByIdempotencyKey(5L, "same-key")).thenReturn(Optional.of(previous));
        assertEquals("PL-OLD", service.createPayment("same-key", request("100.00")).reference());
        verify(wallet, never()).holdFunds(anyLong(), anyLong(), any());
    }

    @Test
    void fraudRejectionIsPersistedWithoutHoldingFunds() {
        when(fraud.evaluate(any())).thenReturn(Optional.of(
                new FraudCheckChain.Rejection("DAILY_PAYMENT_LIMIT", "Daily limit exceeded")));
        var rejected = service.createPayment("idem-4", request("100.00"));
        assertEquals("REJECTED", rejected.state());
        verify(wallet, never()).holdFunds(anyLong(), anyLong(), any());
        verify(audit).recordFraudEvent(any());
    }

    @Test
    void createRejectsMissingKeyAndInvalidAmounts() {
        assertThrows(IllegalArgumentException.class, () -> service.createPayment(" ", request("100.00")));
        when(fraud.evaluate(any())).thenAnswer(invocation -> {
            var context = invocation.<com.paylink.application.fraud.FraudContext>getArgument(0);
            return context.amount().compareTo(new BigDecimal("5.00")) < 0
                    ? Optional.of(new FraudCheckChain.Rejection("SINGLE_PAYMENT_LIMIT", "Amount too small"))
                    : Optional.empty();
        });
        assertEquals("REJECTED", service.createPayment("idem-5", request("1.00")).state());
        assertThrows(IllegalArgumentException.class, () -> service.createPayment("idem-6", request("1.001")));
    }

    @Test
    void inactiveBillerIsRejectedBeforePersistingPayment() {
        when(catalog.findBillerByCode("ELECTRO")).thenReturn(Optional.of(
                new BillerRecord(1L, "ELECTRO", "ElectroCo", "ELECTRICITY", "REST",
                        new BigDecimal("5.00"), new BigDecimal("10000.00"), false)));
        assertThrows(IllegalStateException.class, () -> service.createPayment("idem-7", request("100.00")));
    }

    @Test
    void retryAndCallbackAreIdempotentForTerminalPayments() {
        PaymentRecord completed = payment("COMPLETED");
        when(payments.findByReference("PL-OLD")).thenReturn(Optional.of(completed));
        assertEquals("COMPLETED", service.retryQuery("PL-OLD").state());
        assertEquals("COMPLETED", service.processTopUpNetCallback("PL-OLD", "success").state());
        verify(gateway, never()).queryStatus(anyString());
    }

    @Test
    void callbackRejectsInvalidStatusAndReconciliationRequiresUnknownState() {
        PaymentRecord held = payment("FUNDS_HELD");
        when(payments.findByReference("PL-OLD")).thenReturn(Optional.of(held));
        assertThrows(RuntimeException.class, () -> service.processTopUpNetCallback("PL-OLD", "pending"));
        assertThrows(RuntimeException.class, () -> service.resolveFromReconciliation("PL-OLD", "COMPLETED"));
    }

    private CreatePaymentRequest request(String amount) {
        return new CreatePaymentRequest(5L, null, "ELECTRO", "ELECTRICITY", "METER-1", "BILL-1", amount);
    }

    private BillerRecord biller() {
        return new BillerRecord(1L, "ELECTRO", "ElectroCo", "ELECTRICITY", "REST",
                new BigDecimal("5.00"), new BigDecimal("10000.00"), true);
    }

    private UserRecord user(String status, Instant blockedUntil) {
        return new UserRecord(5L, "Customer", "01000000000", "customer@paylink.local", "hash",
                "CUSTOMER", "BASIC", status, blockedUntil);
    }

    private BillerPaymentResult outcome(BillerPaymentResult.Status status, String reason) {
        return new BillerPaymentResult(status, "EXT-1", "{}", reason);
    }

    private PaymentRecord payment(String state) {
        Instant now = Instant.now();
        return new PaymentRecord(20L, "PL-OLD", 5L, null, 1L, "ELECTRICITY", "METER-1", "BILL-1",
                new BigDecimal("100.00"), new BigDecimal("2.50"), new BigDecimal("102.50"),
                state, null, 0, now, now);
    }

    private PaymentRecord copyWithId(PaymentRecord source, Long id) {
        return new PaymentRecord(id, source.reference(), source.userId(), source.agentId(), source.billerId(),
                source.serviceCode(), source.accountRef(), source.billNumber(), source.billAmount(),
                source.feeAmount(), source.totalAmount(), source.state(), source.failureReason(), source.version(),
                source.createdAt(), source.updatedAt());
    }
}
