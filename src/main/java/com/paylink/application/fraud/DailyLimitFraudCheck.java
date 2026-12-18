package com.paylink.application.fraud;

import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(4)
public class DailyLimitFraudCheck implements FraudCheck {
    @Override
    public String ruleName() {
        return "DAILY_PAYMENT_LIMIT";
    }

    @Override
    public Optional<String> rejectionReason(FraudContext context) {
        if (context.dailyTotal().add(context.totalAmount()).compareTo(context.dailyLimit()) > 0) {
            return Optional.of("Daily payment limit exceeded: " + context.dailyLimit().toPlainString());
        }
        if (context.availableBalance().compareTo(context.totalAmount()) < 0) {
            return Optional.of("Insufficient available funds: available="
                + context.availableBalance().toPlainString() + ", required=" + context.totalAmount().toPlainString());
        }
        return Optional.empty();
    }
}
