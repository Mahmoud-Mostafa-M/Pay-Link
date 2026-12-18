package com.paylink.payments;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** State object defining the only permitted payment lifecycle transitions. */
public enum PaymentState {
    INITIATED,
    REJECTED,
    FUNDS_HELD,
    SENT_TO_BILLER,
    UNKNOWN,
    FAILED,
    REFUNDED,
    COMPLETED;

    private static final Map<PaymentState, Set<PaymentState>> TRANSITIONS = Map.of(
            INITIATED, EnumSet.of(FUNDS_HELD, REJECTED),
            FUNDS_HELD, EnumSet.of(SENT_TO_BILLER),
            SENT_TO_BILLER, EnumSet.of(COMPLETED, FAILED, UNKNOWN),
            UNKNOWN, EnumSet.of(COMPLETED, FAILED, UNKNOWN),
            FAILED, EnumSet.of(REFUNDED),
            REJECTED, EnumSet.noneOf(PaymentState.class),
            REFUNDED, EnumSet.noneOf(PaymentState.class),
            COMPLETED, EnumSet.noneOf(PaymentState.class));

    public PaymentState transitionTo(PaymentState next) {
        if (!TRANSITIONS.get(this).contains(next)) {
            throw new IllegalStateException("Invalid payment state transition: " + this + " -> " + next);
        }
        return next;
    }

    public static PaymentState parse(String value) {
        return switch (value.toUpperCase()) {
            case "FUNDSHELD" -> FUNDS_HELD;
            case "SENTTOBILLER" -> SENT_TO_BILLER;
            default -> PaymentState.valueOf(value.toUpperCase());
        };
    }
}
