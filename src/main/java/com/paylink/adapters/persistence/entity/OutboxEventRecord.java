package com.paylink.adapters.persistence.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "outbox_events", schema = "payments")
public record OutboxEventRecord(
        @Id Long id,
        String aggregateType,
        Long aggregateId,
        String eventType,
        String payload,
        Instant createdAt,
        Instant publishedAt) {
}
