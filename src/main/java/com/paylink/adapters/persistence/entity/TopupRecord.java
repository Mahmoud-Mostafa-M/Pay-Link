package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "topups", schema = "accounts")
public record TopupRecord(
        @Id Long id,
        Long walletId,
        Long agentId,
        String method,
        BigDecimal amount,
        String status) {
}
