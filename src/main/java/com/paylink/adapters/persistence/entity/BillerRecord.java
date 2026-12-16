package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "billers", schema = "catalog")
public record BillerRecord(
        @Id Long id,
        String code,
        String name,
        String serviceType,
        String protocol,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        boolean active) {
}
