package com.paylink.adapters.persistence.entity;

import java.time.LocalDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("settlement_files")
public record SettlementFileRecord(
        @Id Long id,
        Long billerId,
        LocalDate fileDate,
        String filename,
        String status) {
}
