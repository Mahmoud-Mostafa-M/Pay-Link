package com.paylink.adapters.web.dto;

public record CreatePaymentRequest(
        Long userId,
        Long agentId,
        String billerCode,
        String serviceCode,
        String accountRef,
        String billNumber,
        String amount) {
}
