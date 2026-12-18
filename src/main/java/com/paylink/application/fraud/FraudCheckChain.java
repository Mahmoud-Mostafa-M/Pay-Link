package com.paylink.application.fraud;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Runs fraud checks in order and returns the first rejection reason. */
@Component
public class FraudCheckChain {
    private final List<FraudCheck> checks;

    public FraudCheckChain(List<FraudCheck> checks) {
        this.checks = List.copyOf(checks);
    }

    public Optional<Rejection> evaluate(FraudContext context) {
        for (FraudCheck check : checks) {
            Optional<String> reason = check.rejectionReason(context);
            if (reason.isPresent()) {
                return Optional.of(new Rejection(check.ruleName(), reason.get()));
            }
        }
        return Optional.empty();
    }

    public record Rejection(String ruleName, String reason) {
    }
}
