package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "fee_tiers", schema = "fees")
public record FeeTierRecord(
        @Id Long id,
        Long feeRuleId,
        BigDecimal upToAmount,
        BigDecimal fee) {
}
