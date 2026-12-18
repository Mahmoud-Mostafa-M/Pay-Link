package com.paylink.application.fraud;

import java.util.Optional;

/** A single fraud rule in the payment authorization chain. */
public interface FraudCheck {
    String ruleName();

    Optional<String> rejectionReason(FraudContext context);
}
