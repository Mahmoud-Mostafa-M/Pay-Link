package com.paylink.application.retry;

/** A retry request encapsulated as an executable command. */
public interface PaymentCommand {
    void execute();
}
