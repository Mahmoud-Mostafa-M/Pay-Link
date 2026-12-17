package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "settlement_records", schema = "reconciliation")
public record SettlementRecord(
        @Id Long id,
        Long fileId,
        String billerReference,
        BigDecimal amount,
        String status) {
}
