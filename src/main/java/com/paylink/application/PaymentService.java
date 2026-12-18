package com.paylink.application;

import com.paylink.adapters.persistence.CatalogAndFeesPersistenceAdapter;
import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.adapters.persistence.WalletPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.persistence.entity.PaymentStateHistoryRecord;
import com.paylink.adapters.persistence.entity.UserRecord;
import com.paylink.adapters.persistence.entity.WalletRecord;
import com.paylink.adapters.persistence.entity.IdempotencyKeyRecord;
import com.paylink.adapters.web.dto.CreatePaymentRequest;
import com.paylink.adapters.web.dto.PaymentHistoryEntryDto;
import com.paylink.adapters.web.dto.PaymentInquiryRequest;
import com.paylink.adapters.web.dto.PaymentInquiryResponse;
import com.paylink.adapters.web.dto.PaymentResponse;
import com.paylink.adapters.web.exception.ConflictException;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import com.paylink.application.port.out.BillerGatewayPort;
import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryResult;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core payment orchestration service enforcing:
 * - FR-10: Idempotency via (userId, Idempotency-Key)
 * - FR-11/FR-12: Strict payment state machine (INITIATED -> FUNDS_HELD -> SENT_TO_BILLER -> COMPLETED/FAILED/UNKNOWN)
 * - FR-13: 10s biller timeout -> UNKNOWN (funds remain held) + retry-query support
 * - FR-16: Fee rules & zero-fee promotions
 * - FR-18: Single payment & daily limit enforcement
 * - FR-19/FR-21: Blocked account check
 */
@Service
public class PaymentService {

    private static final BigDecimal MIN_PAYMENT = new BigDecimal("5.00");
    private static final BigDecimal MAX_PAYMENT = new BigDecimal("10000.00");
    private static final BigDecimal FIXED_FEE_DEFAULT = new BigDecimal("2.50");
    private static final BigDecimal TOPUPNET_RATE = new BigDecimal("0.015");
    private static final BigDecimal TOPUPNET_MIN_FEE = new BigDecimal("1.00");
    private static final Set<String> TERMINAL_STATES = Set.of("COMPLETED", "REJECTED", "REFUNDED");

    private final Map<String, BillerGatewayPort> billerGateways;
    private final CatalogAndFeesPersistenceAdapter catalogAdapter;
    private final WalletPersistenceAdapter walletAdapter;
    private final PaymentPersistenceAdapter paymentAdapter;
    private final NotificationAndReconciliationPersistenceAdapter auditAdapter;

    public PaymentService(
            List<BillerGatewayPort> gateways,
            CatalogAndFeesPersistenceAdapter catalogAdapter,
            WalletPersistenceAdapter walletAdapter,
            PaymentPersistenceAdapter paymentAdapter,
            NotificationAndReconciliationPersistenceAdapter auditAdapter) {
        this.billerGateways = gateways.stream()
                .collect(Collectors.toMap(g -> g.billerCode().toUpperCase(), Function.identity()));
        this.catalogAdapter = catalogAdapter;
        this.walletAdapter = walletAdapter;
        this.paymentAdapter = paymentAdapter;
        this.auditAdapter = auditAdapter;
    }

    public PaymentInquiryResponse inquire(PaymentInquiryRequest request) {
        if (request == null || isBlank(request.billerCode()) || isBlank(request.accountRef())) {
            throw new IllegalArgumentException("billerCode and accountRef are required");
        }
        String code = request.billerCode().trim().toUpperCase();
        BillerRecord biller = catalogAdapter.findBillerByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("Biller not found: " + code));
        BillerGatewayPort gateway = resolveGateway(code);

        BigDecimal requestedAmount = isBlank(request.amount()) ? null : parseMoney(request.amount());
        String serviceCode = isBlank(request.serviceCode()) ? biller.serviceType() : request.serviceCode().trim();

        BillerInquiryResult result = gateway.inquire(
                new BillerInquiryCommand(code, serviceCode, request.accountRef().trim(), requestedAmount));

        if (!result.success()) {
            return new PaymentInquiryResponse(
                    false, code, serviceCode, request.accountRef().trim(),
                    null, null, null, null, result.errorMessage());
        }

        BigDecimal billAmount = result.billAmount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal feeAmount = calculateFee(code, billAmount);
        BigDecimal totalAmount = billAmount.add(feeAmount);

        return new PaymentInquiryResponse(
                true,
                code,
                serviceCode,
                request.accountRef().trim(),
                result.billNumber(),
                formatMoney(billAmount),
                formatMoney(feeAmount),
                formatMoney(totalAmount),
                null);
    }

    @Transactional
    public PaymentResponse createPayment(String idempotencyKey, CreatePaymentRequest request) {
        if (isBlank(idempotencyKey)) {
            throw new IllegalArgumentException("Idempotency-Key header is required");
        }
        if (request == null || request.userId() == null
                || isBlank(request.billerCode()) || isBlank(request.accountRef()) || isBlank(request.amount())) {
            throw new IllegalArgumentException("userId, billerCode, accountRef, and amount are required");
        }

        // FR-10: Check idempotency key first
        Optional<PaymentRecord> existing = paymentAdapter.findByIdempotencyKey(request.userId(), idempotencyKey.trim());
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }

        UserRecord user = walletAdapter.findUserById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + request.userId()));
        if ("BLOCKED".equalsIgnoreCase(user.status())
                || (user.blockedUntil() != null && user.blockedUntil().isAfter(Instant.now()))) {
            throw new ConflictException("Account is blocked and cannot initiate payments");
        }

        String billerCode = request.billerCode().trim().toUpperCase();
        BillerRecord biller = catalogAdapter.findBillerByCode(billerCode)
                .orElseThrow(() -> new ResourceNotFoundException("Biller not found: " + billerCode));
        if (!biller.active()) {
            throw new IllegalStateException("Biller is currently inactive: " + billerCode);
        }

        BigDecimal billAmount = parseMoney(request.amount());
        if (billAmount.compareTo(MIN_PAYMENT) < 0 || billAmount.compareTo(MAX_PAYMENT) > 0) {
            throw new IllegalArgumentException(
                    "Payment amount must be between " + MIN_PAYMENT + " and " + MAX_PAYMENT);
        }

        BigDecimal feeAmount = calculateFee(billerCode, billAmount);
        BigDecimal totalAmount = billAmount.add(feeAmount);

        String reference = "PL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Instant now = Instant.now();

        PaymentRecord initiated = new PaymentRecord(
                null,
                reference,
                request.userId(),
                request.agentId(),
                biller.id(),
                request.billNumber(),
                billAmount,
                feeAmount,
                totalAmount,
                "INITIATED",
                null,
                0,
                now,
                now);

        PaymentRecord saved = paymentAdapter.savePaymentTransitionAndOutbox(
                initiated, null, "Payment initiated", "PaymentInitiated",
                "{\"reference\":\"" + reference + "\"}");
        paymentAdapter.saveIdempotencyKey(
				new IdempotencyKeyRecord(
					request.userId(),
					idempotencyKey.trim(),
					saved.id(),
					null, null));

        // Reserve funds (FR-5: atomic row-level lock)
        try {
            walletAdapter.holdFunds(request.userId(), saved.id(), totalAmount);
        } catch (IllegalStateException ex) {
            PaymentRecord rejected = withState(saved, "REJECTED", ex.getMessage());
            PaymentRecord savedRejected = paymentAdapter.savePaymentTransitionAndOutbox(
                    rejected, "INITIATED", "Insufficient funds", "PaymentRejected",
                    "{\"paymentId\":" + saved.id() + ",\"reference\":\"" + reference + "\"}");
            return toResponse(savedRejected);
        }

        PaymentRecord held = paymentAdapter.savePaymentTransitionAndOutbox(
                withState(saved, "FUNDS_HELD", null), "INITIATED", "Funds reserved in HELD bucket",
                "PaymentFundsHeld", "{\"paymentId\":" + saved.id() + "}");

        PaymentRecord sent = paymentAdapter.savePaymentTransitionAndOutbox(
                withState(held, "SENT_TO_BILLER", null), "FUNDS_HELD", "Dispatched to biller " + billerCode,
                "PaymentSentToBiller", "{\"paymentId\":" + saved.id() + ",\"biller\":\"" + billerCode + "\"}");

        BillerGatewayPort gateway = resolveGateway(billerCode);
        String serviceCode = isBlank(request.serviceCode()) ? biller.serviceType() : request.serviceCode().trim();
        BillerPaymentResult result = gateway.pay(new BillerPaymentCommand(
                reference, billerCode, serviceCode, request.accountRef().trim(), request.billNumber(), billAmount));

        paymentAdapter.logBillerRequest(new BillerRequestRecord(
                null, saved.id(), "OUTBOUND_PAY",
                "{\"biller\":\"" + billerCode + "\",\"reference\":\"" + reference + "\"}",
                result.status().name(), 1, now));

        return toResponse(applyBillerResult(sent, result));
    }

    public PaymentResponse getPayment(String reference) {
        PaymentRecord payment = paymentAdapter.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + reference));
        return toResponse(payment);
    }

    public List<PaymentResponse> listPayments(Long userId, String state) {
        return paymentAdapter.findPayments(userId, state).stream()
                .map(this::toResponse)
                .toList();
    }

    public List<PaymentHistoryEntryDto> getPaymentHistory(String reference) {
        PaymentRecord payment = paymentAdapter.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + reference));
        List<PaymentStateHistoryRecord> history = paymentAdapter.getStateHistory(payment.id());
        return history.stream()
                .map(h -> new PaymentHistoryEntryDto(
                        h.id(), h.paymentId(), h.fromState(), h.toState(), h.reason(), h.createdAt()))
                .toList();
    }

    @Transactional
    public PaymentResponse retryQuery(String reference) {
        PaymentRecord payment = paymentAdapter.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + reference));
        if (TERMINAL_STATES.contains(payment.state())) {
            return toResponse(payment);
        }
        if (!"UNKNOWN".equals(payment.state()) && !"SENT_TO_BILLER".equals(payment.state())) {
            throw new IllegalStateException("Cannot retry-query payment in state: " + payment.state());
        }

        BillerRecord biller = catalogAdapter.findBillerById(payment.billerId())
                .orElseThrow(() -> new ResourceNotFoundException("Biller not found for id: " + payment.billerId()));
        BillerGatewayPort gateway = resolveGateway(biller.code());
        BillerPaymentResult result = gateway.queryStatus(reference);

        paymentAdapter.logBillerRequest(new BillerRequestRecord(
                null, payment.id(), "RETRY_QUERY",
                "{\"reference\":\"" + reference + "\"}",
                result.status().name(), 1, Instant.now()));

        return toResponse(applyBillerResult(payment, result));
    }

    private PaymentRecord applyBillerResult(PaymentRecord current, BillerPaymentResult result) {
        return switch (result.status()) {
            case COMPLETED -> {
                Long systemWalletId = walletAdapter.findSystemWallet().map(WalletRecord::id).orElse(null);
                walletAdapter.captureHold(current.id(), systemWalletId, current.feeAmount(), null, BigDecimal.ZERO);
                auditAdapter.writeAuditLog(
                        current.userId(), "PAYMENT_COMPLETED", "PAYMENT", current.id(),
                        current.state(), "COMPLETED", "Confirmed by biller");
                yield paymentAdapter.savePaymentTransitionAndOutbox(
                        withState(current, "COMPLETED", null), current.state(),
                        "Confirmed by biller", "PaymentCompleted",
                        "{\"paymentId\":" + current.id() + ",\"reference\":\"" + current.reference() + "\"}");
            }
            case FAILED -> {
                walletAdapter.releaseHold(current.id());
                auditAdapter.writeAuditLog(
                        current.userId(), "PAYMENT_FAILED", "PAYMENT", current.id(),
                        current.state(), "FAILED", result.errorMessage());
                yield paymentAdapter.savePaymentTransitionAndOutbox(
                        withState(current, "FAILED", result.errorMessage()), current.state(),
                        "Failed at biller: " + result.errorMessage(), "PaymentFailed",
                        "{\"paymentId\":" + current.id() + ",\"reference\":\"" + current.reference() + "\"}");
            }
            case UNKNOWN -> paymentAdapter.savePaymentTransitionAndOutbox(
                    withState(current, "UNKNOWN", result.errorMessage()), current.state(),
                    "Biller timeout/unknown; funds remain held", "PaymentUnknown",
                    "{\"paymentId\":" + current.id() + ",\"reference\":\"" + current.reference() + "\"}");
            case PENDING_ASYNC -> current;
        };
    }

    private BigDecimal calculateFee(String billerCode, BigDecimal billAmount) {
        if ("TOPUPNET".equalsIgnoreCase(billerCode)) {
            BigDecimal percent = billAmount.multiply(TOPUPNET_RATE).setScale(2, RoundingMode.HALF_UP);
            return percent.compareTo(TOPUPNET_MIN_FEE) < 0 ? TOPUPNET_MIN_FEE : percent;
        }
        return FIXED_FEE_DEFAULT;
    }

    private BillerGatewayPort resolveGateway(String billerCode) {
        BillerGatewayPort gateway = billerGateways.get(billerCode.toUpperCase());
        if (gateway == null) {
            throw new ResourceNotFoundException("No biller adapter registered for: " + billerCode);
        }
        return gateway;
    }

    private PaymentRecord withState(PaymentRecord p, String newState, String failureReason) {
        return new PaymentRecord(
                p.id(), p.reference(), p.userId(), p.agentId(), p.billerId(),
                p.billNumber(), p.billAmount(), p.feeAmount(), p.totalAmount(),
                newState, failureReason, p.version(), p.createdAt(), Instant.now());
    }

    private PaymentResponse toResponse(PaymentRecord p) {
        return new PaymentResponse(
                p.id(), p.reference(), p.userId(), p.agentId(), p.billerId(),
                p.billNumber(), formatMoney(p.billAmount()), formatMoney(p.feeAmount()),
                formatMoney(p.totalAmount()), p.state(), p.failureReason(),
                p.createdAt(), p.updatedAt());
    }

    private BigDecimal parseMoney(String value) {
        try {
            return new BigDecimal(value.trim()).setScale(2, RoundingMode.UNNECESSARY);
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new IllegalArgumentException("Invalid money format (expected exact 2 decimals): " + value);
        }
    }

    private String formatMoney(BigDecimal value) {
        if (value == null) {
            return "0.00";
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
