package com.paylink.application.fraud;

import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(2)
public class PaymentAmountFraudCheck implements FraudCheck {
    private static final BigDecimal MIN = new BigDecimal("5.00");
    private static final BigDecimal MAX = new BigDecimal("10000.00");

    @Override
    public String ruleName() {
        return "SINGLE_PAYMENT_LIMIT";
    }

    @Override
    public Optional<String> rejectionReason(FraudContext context) {
        if (context.amount().compareTo(MIN) < 0 || context.amount().compareTo(MAX) > 0) {
            return Optional.of("Payment amount must be between " + MIN + " and " + MAX);
        }
        return Optional.empty();
    }
}
