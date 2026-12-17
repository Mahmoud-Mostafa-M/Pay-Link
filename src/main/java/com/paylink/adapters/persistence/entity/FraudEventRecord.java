package com.paylink.adapters.persistence.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "fraud_events", schema = "fraud")
public record FraudEventRecord(
        @Id Long id,
        Long userId,
        Long paymentId,
        String ruleName,
        String result,
        Instant createdAt) {
}
