package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "fee_rules", schema = "fees")
public record FeeRuleRecord(
        @Id Long id,
        Long billerId,
        String type,
        BigDecimal value,
        BigDecimal minFee) {
}
