package com.paylink.application.retry;

import com.paylink.application.PaymentService;

/** Command that asks the biller adapter to query a payment's current status. */
public class RetryPaymentCommand implements PaymentCommand {
    private final PaymentService paymentService;
    private final String reference;

    public RetryPaymentCommand(PaymentService paymentService, String reference) {
        this.paymentService = paymentService;
        this.reference = reference;
    }

    @Override
    public void execute() {
        paymentService.retryQuery(reference);
    }
}
