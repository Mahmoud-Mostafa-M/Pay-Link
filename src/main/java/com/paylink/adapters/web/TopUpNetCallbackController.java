package com.paylink.adapters.web;

import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.web.dto.TopUpNetCallbackRequest;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import java.time.Instant;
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

    public TopUpNetCallbackController(PaymentPersistenceAdapter paymentAdapter) {
        this.paymentAdapter = paymentAdapter;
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

        String nextState = "success".equalsIgnoreCase(request.status()) ? "COMPLETED" : "FAILED";
        PaymentRecord updated = new PaymentRecord(
                payment.id(),
                payment.reference(),
                payment.userId(),
                payment.agentId(),
                payment.billerId(),
                payment.billNumber(),
                payment.billAmount(),
                payment.feeAmount(),
                payment.totalAmount(),
                nextState,
                "FAILED".equals(nextState) ? "TopUpNet callback reported failure" : null,
                payment.version(),
                payment.createdAt(),
                Instant.now());

        paymentAdapter.savePaymentTransitionAndOutbox(
                updated,
                payment.state(),
                "TopUpNet async callback: " + request.status(),
                "COMPLETED".equals(nextState) ? "PaymentCompleted" : "PaymentFailed",
                "{\"paymentId\":" + payment.id() + ",\"reference\":\"" + payment.reference() + "\"}");

        return ResponseEntity.ok().build();
    }
}
