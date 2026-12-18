package com.paylink.adapters.web.dto;

import java.time.Instant;

public record LedgerEntryResponse(
        Long id,
        Long paymentId,
        String entryType,
        String bucket,
        String amount,
        String reason,
        Instant createdAt) {}
