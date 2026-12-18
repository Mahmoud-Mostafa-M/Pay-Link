package com.paylink.fees;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class FixedFeeStrategy implements FeeCalculationStrategy {
    @Override
    public String type() {
        return "FIXED";
    }

    @Override
    public BigDecimal calculate(BigDecimal billAmount, BigDecimal configuredValue, BigDecimal minimumFee,
            List<FeeTierRecord> tiers) {
        return configuredValue.max(minimumFee);
    }
}
