package com.paylink.adapters.web.dto;

public record RegisterRequest(
        String name,
        String phone,
        String role) {}
