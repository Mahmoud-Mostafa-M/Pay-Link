package com.paylink.adapters.persistence.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "biller_requests", schema = "integrations")
public record BillerRequestRecord(
        @Id Long id,
        Long paymentId,
        String direction,
        String payload,
        String status,
        int attemptNo,
        Instant nextRetryAt) {
}
