package com.paylink.adapters.persistence.entity;

import java.time.LocalDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "settlement_files", schema = "reconciliation")
public record SettlementFileRecord(
        @Id Long id,
        Long billerId,
        LocalDate fileDate,
        String filename,
        String status) {
}
