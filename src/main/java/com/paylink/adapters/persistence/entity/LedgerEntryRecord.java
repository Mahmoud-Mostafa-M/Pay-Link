package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("ledger_entries")
public record LedgerEntryRecord(
        @Id Long id,
        Long walletId,
        Long paymentId,
        String entryType,
        BigDecimal amount,
        String bucket,
        String reason,
        Instant createdAt) {
}
