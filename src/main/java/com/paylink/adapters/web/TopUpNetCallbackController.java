package com.paylink.adapters.web;

import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.web.dto.TopUpNetCallbackRequest;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import com.paylink.application.PaymentService;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Asynchronous callback endpoint for TopUpNet (FR-14).
 * Endpoint: POST /api/callbacks/topupnet
 * Duplicate callbacks for payments already in a terminal state are logged and ignored.
 */
@RestController
@RequestMapping("/api/callbacks")
public class TopUpNetCallbackController {

    private static final Set<String> TERMINAL_STATES = Set.of("COMPLETED", "REJECTED", "REFUNDED");

    private final PaymentPersistenceAdapter paymentAdapter;
    private final PaymentService paymentService;

    public TopUpNetCallbackController(PaymentPersistenceAdapter paymentAdapter, PaymentService paymentService) {
        this.paymentAdapter = paymentAdapter;
        this.paymentService = paymentService;
    }

    @PostMapping("/topupnet")
    public ResponseEntity<Void> handleCallback(@RequestBody TopUpNetCallbackRequest request) {
        if (request == null || request.reference() == null || request.status() == null) {
            throw new IllegalArgumentException("reference and status are required");
        }
        PaymentRecord payment = paymentAdapter.findByReference(request.reference())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment not found for reference: " + request.reference()));

        paymentAdapter.logBillerRequest(new BillerRequestRecord(
                null,
                payment.id(),
                "CALLBACK_IN",
                "{\"reference\":\"" + request.reference() + "\",\"status\":\"" + request.status() + "\"}",
                TERMINAL_STATES.contains(payment.state()) ? "DUPLICATE_IGNORED" : "RECEIVED",
                1,
                null));

        if (TERMINAL_STATES.contains(payment.state())) {
            return ResponseEntity.ok().build();
        }

        paymentService.processTopUpNetCallback(request.reference(), request.status());

        return ResponseEntity.ok().build();
    }
}
