package com.paylink.adapters.web.dto;

public record BalanceResponse(
        String available,
        String held) {}
