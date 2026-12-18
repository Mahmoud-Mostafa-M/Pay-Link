package com.paylink.application.notification;

/** Observer event emitted after a payment reaches a customer-visible outcome. */
public record PaymentOutcomeEvent(
        Long paymentId,
        Long userId,
        String reference,
        String amount,
        String state,
        String reason) {

    public String payload() {
        return "Payment " + reference + " for EGP " + amount + " is " + state
                + (reason == null || reason.isBlank() ? "." : ": " + reason);
    }
}
