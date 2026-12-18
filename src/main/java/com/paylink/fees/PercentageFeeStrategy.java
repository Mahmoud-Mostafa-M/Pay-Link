package com.paylink.fees;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class PercentageFeeStrategy implements FeeCalculationStrategy {
    @Override
    public String type() {
        return "PERCENT";
    }

    @Override
    public BigDecimal calculate(BigDecimal billAmount, BigDecimal configuredValue, BigDecimal minimumFee,
            List<FeeTierRecord> tiers) {
        return billAmount.multiply(configuredValue).setScale(2, RoundingMode.HALF_UP).max(minimumFee);
    }
}
