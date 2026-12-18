package com.paylink.adapters.web.dto;

public record AccountResponse(
        Long id,
        String name,
        String phone,
        String role,
        String verificationLevel,
        boolean hasWallet,
        boolean blocked) {}
