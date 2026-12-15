package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("reconciliation_differences")
public record ReconciliationDifferenceRecord(
        @Id Long id,
        Long fileId,
        Long paymentId,
        Long reviewedBy,
        String differenceType,
        String reviewStatus) {
}
