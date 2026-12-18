package com.paylink.adapters.web;

import com.paylink.adapters.web.dto.CreatePaymentRequest;
import com.paylink.adapters.web.dto.PaymentHistoryEntryDto;
import com.paylink.adapters.web.dto.PaymentInquiryRequest;
import com.paylink.adapters.web.dto.PaymentInquiryResponse;
import com.paylink.adapters.web.dto.PaymentResponse;
import com.paylink.application.PaymentService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Core Payments & Inquiries REST Controller:
 * - POST /api/payments/inquire
 * - POST /api/payments
 * - GET  /api/payments
 * - GET  /api/payments/{reference}
 * - GET  /api/payments/{reference}/history
 * - POST /api/payments/{reference}/retry-query
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/inquire")
    public ResponseEntity<PaymentInquiryResponse> inquire(@RequestBody PaymentInquiryRequest request) {
        return ResponseEntity.ok(paymentService.inquire(request));
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> createPayment(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody CreatePaymentRequest request) {
        PaymentResponse response = paymentService.createPayment(idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<PaymentResponse>> listPayments(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String state) {
        return ResponseEntity.ok(paymentService.listPayments(userId, state));
    }

    @GetMapping("/{reference}")
    public ResponseEntity<PaymentResponse> getPayment(@PathVariable String reference) {
        return ResponseEntity.ok(paymentService.getPayment(reference));
    }

    @GetMapping("/{reference}/history")
    public ResponseEntity<List<PaymentHistoryEntryDto>> getPaymentHistory(@PathVariable String reference) {
        return ResponseEntity.ok(paymentService.getPaymentHistory(reference));
    }

    @PostMapping("/{reference}/retry-query")
    public ResponseEntity<PaymentResponse> retryQuery(@PathVariable String reference) {
        return ResponseEntity.ok(paymentService.retryQuery(reference));
    }
}
