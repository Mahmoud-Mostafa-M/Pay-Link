package com.paylink.adapters.web.dto;

public record TopUpRequest(
        String amount,
        String method,
        Long agentId) {}
