package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("fee_tiers")
public record FeeTierRecord(
        @Id Long id,
        Long feeRuleId,
        BigDecimal upToAmount,
        BigDecimal fee) {
}
