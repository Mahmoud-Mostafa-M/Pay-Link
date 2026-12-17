package com.paylink.adapters.persistence.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "audit_logs", schema = "audit")
public record AuditLogRecord(
        @Id Long id,
        Long actorId,
        String action,
        String entityType,
        Long entityId,
        String oldValue,
        String newValue,
        String reason,
        Instant createdAt) {
}
