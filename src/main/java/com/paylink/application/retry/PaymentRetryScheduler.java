package com.paylink.application.retry;

import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.application.PaymentService;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Polls due biller status queries and executes each as an independent Command. */
@Component
public class PaymentRetryScheduler {
    private static final System.Logger LOGGER = System.getLogger(PaymentRetryScheduler.class.getName());
    private final PaymentPersistenceAdapter payments;
    private final PaymentService paymentService;

    public PaymentRetryScheduler(PaymentPersistenceAdapter payments, PaymentService paymentService) {
        this.payments = payments;
        this.paymentService = paymentService;
    }

        @Scheduled(
            fixedDelayString = "${paylink.payment.retry-poll-ms:15000}",
            initialDelayString = "${paylink.payment.retry-initial-delay-ms:15000}")
    public void dispatchDueRetries() {
        for (String reference : payments.findDuePaymentReferences(Instant.now(), 100)) {
            PaymentCommand command = new RetryPaymentCommand(paymentService, reference);
            try {
                command.execute();
            } catch (RuntimeException ex) {
                LOGGER.log(System.Logger.Level.ERROR,
                        "Retry command failed for payment " + reference, ex);
            }
        }
    }
}
