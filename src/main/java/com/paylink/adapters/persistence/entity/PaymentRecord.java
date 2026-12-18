package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "payments", schema = "payments")
public record PaymentRecord(
        @Id Long id,
        String reference,
        Long userId,
        Long agentId,
        Long billerId,
        String serviceCode,
        String accountRef,
        String billNumber,
        BigDecimal billAmount,
        BigDecimal feeAmount,
        BigDecimal totalAmount,
        String state,
        String failureReason,
        @Version Integer version,
        Instant createdAt,
        Instant updatedAt) {
}
