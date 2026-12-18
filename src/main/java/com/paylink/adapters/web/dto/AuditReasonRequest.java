package com.paylink.adapters.web.dto;

public record AuditReasonRequest(
        Long actorId,
        String reason) {}
