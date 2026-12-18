package com.paylink.application.port.out;

import java.math.BigDecimal;

/**
 * Outbound port isolating PayLink core payment logic from biller-specific protocols
 * (REST/JSON, SOAP/XML, async callback REST/JSON, and batch CSV).
 */
public interface BillerGatewayPort {

    String billerCode();

    String protocol();

    BillerInquiryResult inquire(BillerInquiryCommand command);

    BillerPaymentResult pay(BillerPaymentCommand command);

    BillerPaymentResult queryStatus(String paymentReference);

    record BillerInquiryCommand(
            String billerCode,
            String serviceCode,
            String accountRef,
            BigDecimal amount) {
    }

    record BillerInquiryResult(
            boolean success,
            String billNumber,
            BigDecimal billAmount,
            String errorMessage) {
    }

    record BillerPaymentCommand(
            String paymentReference,
            String billerCode,
            String serviceCode,
            String accountRef,
            String billNumber,
            BigDecimal amount) {
    }

    record BillerPaymentResult(
            Status status,
            String billerReference,
            String rawPayload,
            String errorMessage) {

        public enum Status {
            COMPLETED,
            FAILED,
            PENDING_ASYNC,
            UNKNOWN
        }
    }
}
