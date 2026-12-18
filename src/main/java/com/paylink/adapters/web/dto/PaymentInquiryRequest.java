package com.paylink.adapters.web.dto;

public record PaymentInquiryRequest(
        String billerCode,
        String serviceCode,
        String accountRef,
        String amount) {
}
