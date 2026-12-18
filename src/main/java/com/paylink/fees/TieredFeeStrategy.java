package com.paylink.fees;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TieredFeeStrategy implements FeeCalculationStrategy {
    @Override
    public String type() {
        return "TIERED";
    }

    @Override
    public BigDecimal calculate(BigDecimal billAmount, BigDecimal configuredValue, BigDecimal minimumFee,
            List<FeeTierRecord> tiers) {
        BigDecimal tierFee = tiers.stream()
                .sorted(Comparator.comparing(FeeTierRecord::upToAmount))
                .filter(tier -> billAmount.compareTo(tier.upToAmount()) <= 0)
                .findFirst()
                .or(() -> tiers.stream().max(Comparator.comparing(FeeTierRecord::upToAmount)))
                .map(FeeTierRecord::fee)
                .orElse(configuredValue);
        return tierFee.max(minimumFee);
    }
}
