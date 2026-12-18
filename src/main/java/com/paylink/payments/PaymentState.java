package com.paylink.payments;

public enum PaymentState {
    INITIATED,
    REJECTED,
    FUNDSHELD,
    SENTTOBILLER,
    UNKNOWN,
    FAILED,
    REFUNDED,
    COMPLETED,

}
