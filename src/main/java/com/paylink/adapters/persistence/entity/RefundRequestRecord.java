package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("refund_requests")
public record RefundRequestRecord(
        @Id Long id,
        Long paymentId,
        Long requestedBy,
        Long approvedBy,
        String status,
        String reason) {
}
