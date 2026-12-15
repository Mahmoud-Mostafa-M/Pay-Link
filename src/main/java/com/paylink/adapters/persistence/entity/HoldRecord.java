package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("holds")
public record HoldRecord(
        @Id Long id,
        Long walletId,
        Long paymentId,
        BigDecimal amount,
        String status) {
}
