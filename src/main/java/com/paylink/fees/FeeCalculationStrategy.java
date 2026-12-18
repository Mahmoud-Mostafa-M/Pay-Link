package com.paylink.fees;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.math.BigDecimal;
import java.util.List;

/** Strategy contract for biller-specific fee calculation rules. */
public interface FeeCalculationStrategy {
    String type();

    BigDecimal calculate(BigDecimal billAmount, BigDecimal configuredValue, BigDecimal minimumFee,
            List<FeeTierRecord> tiers);
}
