package com.paylink.adapters.web.dto;

public record PaymentInquiryResponse(
        boolean success,
        String billerCode,
        String serviceCode,
        String accountRef,
        String billNumber,
        String billAmount,
        String feeAmount,
        String totalAmount,
        String errorMessage) {
}
