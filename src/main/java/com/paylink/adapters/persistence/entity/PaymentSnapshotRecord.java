package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "payment_snapshots", schema = "reconciliation")
public record PaymentSnapshotRecord(
        @Id Long paymentId,
        int version,
        String billerReference,
        Long billerId,
        BigDecimal amount,
        String state,
        Instant updatedAt) {
}
