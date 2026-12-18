package com.paylink.payments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PaymentStateTransitionTest {
    @Test
    void shouldAcceptLifecycleAndFailureRefundTransitions() {
        assertEquals(PaymentState.FUNDS_HELD, PaymentState.INITIATED.transitionTo(PaymentState.FUNDS_HELD));
        assertEquals(PaymentState.SENT_TO_BILLER, PaymentState.FUNDS_HELD.transitionTo(PaymentState.SENT_TO_BILLER));
        assertEquals(PaymentState.UNKNOWN, PaymentState.SENT_TO_BILLER.transitionTo(PaymentState.UNKNOWN));
        assertEquals(PaymentState.COMPLETED, PaymentState.UNKNOWN.transitionTo(PaymentState.COMPLETED));
        assertEquals(PaymentState.REFUNDED, PaymentState.FAILED.transitionTo(PaymentState.REFUNDED));
    }

    @Test
    void shouldRejectOutOfOrderAndTerminalTransitions() {
        assertThrows(IllegalStateException.class,
                () -> PaymentState.INITIATED.transitionTo(PaymentState.COMPLETED));
        assertThrows(IllegalStateException.class,
                () -> PaymentState.COMPLETED.transitionTo(PaymentState.REFUNDED));
        assertThrows(IllegalStateException.class,
                () -> PaymentState.REJECTED.transitionTo(PaymentState.FUNDS_HELD));
    }

    @Test
    void shouldParseLegacyAndPersistedStateNames() {
        assertEquals(PaymentState.FUNDS_HELD, PaymentState.parse("FUNDS_HELD"));
        assertEquals(PaymentState.FUNDS_HELD, PaymentState.parse("FUNDSHELD"));
        assertEquals(PaymentState.SENT_TO_BILLER, PaymentState.parse("SENTTOBILLER"));
    }
}
