package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("settlement_records")
public record SettlementRecordRow(
        @Id Long id,
        Long fileId,
        String billerReference,
        BigDecimal amount,
        String status) {
}
