package com.paylink.adapters.persistence.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("biller_requests")
public record BillerRequestRecord(
        @Id Long id,
        Long paymentId,
        String direction,
        String payload,
        String status,
        Integer attemptNo,
        Instant nextRetryAt) {
}
