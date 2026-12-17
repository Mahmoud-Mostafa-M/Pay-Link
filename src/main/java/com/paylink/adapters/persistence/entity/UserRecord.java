package com.paylink.adapters.persistence.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "users", schema = "accounts")
public record UserRecord(
        @Id Long id,
        String name,
        String phone,
        String email,
        String passwordHash,
        String role,
        String verificationLevel,
        String status,
        Instant blockedUntil) {
}
