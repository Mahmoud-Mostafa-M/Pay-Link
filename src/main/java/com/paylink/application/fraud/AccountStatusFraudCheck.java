package com.paylink.application.fraud;

import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class AccountStatusFraudCheck implements FraudCheck {
    @Override
    public String ruleName() {
        return "ACCOUNT_STATUS";
    }

    @Override
    public Optional<String> rejectionReason(FraudContext context) {
        if ("BLOCKED".equalsIgnoreCase(context.user().status())
                || (context.user().blockedUntil() != null && context.user().blockedUntil().isAfter(context.now()))) {
            return Optional.of("Account is blocked and cannot initiate payments");
        }
        return Optional.empty();
    }
}
