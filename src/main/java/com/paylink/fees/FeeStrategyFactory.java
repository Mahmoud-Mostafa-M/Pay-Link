package com.paylink.fees;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Resolves the Strategy implementation matching a persisted fee rule. */
@Component
public class FeeStrategyFactory {
    private final Map<String, FeeCalculationStrategy> strategies;

    public FeeStrategyFactory(List<FeeCalculationStrategy> strategies) {
        this.strategies = strategies.stream().collect(Collectors.toUnmodifiableMap(
                strategy -> strategy.type().toUpperCase(), Function.identity()));
    }

    public BigDecimal calculate(String type, BigDecimal amount, BigDecimal value, BigDecimal minimum,
            List<FeeTierRecord> tiers) {
        FeeCalculationStrategy strategy = strategies.get(type.toUpperCase());
        if (strategy == null) {
            throw new IllegalArgumentException("Unsupported fee strategy: " + type);
        }
        return strategy.calculate(amount, value, minimum, tiers);
    }
}
