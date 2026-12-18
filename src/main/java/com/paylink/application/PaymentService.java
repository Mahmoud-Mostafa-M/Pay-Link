package com.paylink.application;

import com.paylink.adapters.persistence.CatalogAndFeesPersistenceAdapter;
import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.adapters.persistence.WalletPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import com.paylink.adapters.persistence.entity.FraudEventRecord;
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
import com.paylink.application.fraud.FraudCheckChain;
import com.paylink.application.fraud.FraudContext;
import com.paylink.application.notification.PaymentOutcomeEvent;
import com.paylink.application.port.out.BillerGatewayFactory;
import com.paylink.application.port.out.BillerGatewayPort;
import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerInquiryResult;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentCommand;
import com.paylink.application.port.out.BillerGatewayPort.BillerPaymentResult;
import com.paylink.fees.FeeStrategyFactory;
import com.paylink.payments.PaymentState;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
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

    private static final BigDecimal FIXED_FEE_DEFAULT = new BigDecimal("2.50");
    private static final BigDecimal TOPUPNET_RATE = new BigDecimal("0.015");
    private static final BigDecimal TOPUPNET_MIN_FEE = new BigDecimal("1.00");
    private static final Set<String> TERMINAL_STATES = Set.of("COMPLETED", "REJECTED", "REFUNDED");
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    private final BillerGatewayFactory billerGatewayFactory;
    private final FeeStrategyFactory feeStrategyFactory;
    private final FraudCheckChain fraudChecks;
    private final ApplicationEventPublisher events;
    private final CatalogAndFeesPersistenceAdapter catalogAdapter;
    private final WalletPersistenceAdapter walletAdapter;
    private final PaymentPersistenceAdapter paymentAdapter;
    private final NotificationAndReconciliationPersistenceAdapter auditAdapter;

    public PaymentService(
            BillerGatewayFactory billerGatewayFactory,
            FeeStrategyFactory feeStrategyFactory,
            FraudCheckChain fraudChecks,
            ApplicationEventPublisher events,
            CatalogAndFeesPersistenceAdapter catalogAdapter,
            WalletPersistenceAdapter walletAdapter,
            PaymentPersistenceAdapter paymentAdapter,
            NotificationAndReconciliationPersistenceAdapter auditAdapter) {
        this.billerGatewayFactory = billerGatewayFactory;
        this.feeStrategyFactory = feeStrategyFactory;
        this.fraudChecks = fraudChecks;
        this.events = events;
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
        BillerGatewayPort gateway = billerGatewayFactory.forBiller(code);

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
                || isBlank(request.billerCode()) || isBlank(request.accountRef())) {
            throw new IllegalArgumentException("userId, billerCode, and accountRef are required");
        }

        // FR-10: Check idempotency key first
        paymentAdapter.lockIdempotencyKey(request.userId(), idempotencyKey.trim());
        Optional<PaymentRecord> existing = paymentAdapter.findByIdempotencyKey(request.userId(), idempotencyKey.trim());
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }

        UserRecord user = walletAdapter.findUserById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + request.userId()));
        String billerCode = request.billerCode().trim().toUpperCase();
        BillerRecord biller = catalogAdapter.findBillerByCode(billerCode)
                .orElseThrow(() -> new ResourceNotFoundException("Biller not found: " + billerCode));
        if (!biller.active()) {
            throw new IllegalStateException("Biller is currently inactive: " + billerCode);
        }

        String serviceCode = isBlank(request.serviceCode()) ? biller.serviceType() : request.serviceCode().trim();
        BigDecimal billAmount;
        String billNumber = request.billNumber();
        if (isBlank(request.amount())) {
            BillerInquiryResult inquiry = billerGatewayFactory.forBiller(billerCode).inquire(new BillerInquiryCommand(
                    billerCode, serviceCode, request.accountRef().trim(), null));
            if (!inquiry.success() || inquiry.billAmount() == null) {
                throw new IllegalArgumentException(inquiry.errorMessage() == null
                        ? "Could not retrieve bill amount" : inquiry.errorMessage());
            }
            billAmount = inquiry.billAmount().setScale(2, RoundingMode.HALF_UP);
            if (isBlank(billNumber)) {
                billNumber = inquiry.billNumber();
            }
        } else {
            billAmount = parseMoney(request.amount());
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
                serviceCode,
                request.accountRef().trim(),
                billNumber,
                billAmount,
                feeAmount,
                totalAmount,
                "INITIATED",
                null,
                null,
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
                    requestHash(request), null));

    long velocityWindow = settingLong("fraud.velocity.window_seconds", 60L);
    int maxPayments = Math.toIntExact(settingLong("fraud.velocity.max_payments", 5L));
    long blockSeconds = settingLong("fraud.velocity.block_seconds", 600L);
    Instant dayStart = LocalDate.now(CAIRO).atStartOfDay(CAIRO).toInstant();
    boolean verified = "VERIFIED".equalsIgnoreCase(user.verificationLevel());
    BigDecimal dailyLimit = settingDecimal("daily_limit." + (verified ? "verified" : "basic"),
        verified ? "30000.00" : "5000.00");
    BigDecimal dailyTotal = paymentAdapter.sumDailyUserPayments(request.userId(), dayStart)
        .subtract(totalAmount).max(BigDecimal.ZERO);
    BigDecimal available = walletAdapter.findWalletByUserId(request.userId())
        .map(wallet -> walletAdapter.getAvailableBalance(wallet.id()))
        .orElse(BigDecimal.ZERO);
    FraudContext fraudContext = new FraudContext(user, billAmount, totalAmount, dailyTotal,
        paymentAdapter.countRecentPayments(request.userId(), now.minusSeconds(velocityWindow)),
        available, now, dailyLimit, maxPayments, velocityWindow, blockSeconds);
    var rejection = fraudChecks.evaluate(fraudContext);
    if (rejection.isPresent()) {
        var rule = rejection.get();
        auditAdapter.recordFraudEvent(new FraudEventRecord(
            null, request.userId(), saved.id(), rule.ruleName(), "REJECTED", now));
        PaymentRecord rejected = paymentAdapter.savePaymentTransitionAndOutbox(
            withState(saved, "REJECTED", rule.reason()), "INITIATED", rule.reason(),
            "PaymentRejected", "{\"paymentId\":" + saved.id() + ",\"reason\":\""
                + rule.reason() + "\"}");
        return toResponse(rejected);
    }

        // Reserve funds (FR-5: atomic row-level lock)
        if (walletAdapter.tryHoldFunds(request.userId(), saved.id(), totalAmount).isEmpty()) {
            String insufficientFunds = "Insufficient available funds";
            PaymentRecord rejected = withState(saved, "REJECTED", insufficientFunds);
            PaymentRecord savedRejected = paymentAdapter.savePaymentTransitionAndOutbox(
                    rejected, "INITIATED", insufficientFunds, "PaymentRejected",
                    "{\"paymentId\":" + saved.id() + ",\"reference\":\"" + reference + "\"}");
            return toResponse(savedRejected);
        }

        PaymentRecord held = paymentAdapter.savePaymentTransitionAndOutbox(
                withState(saved, "FUNDS_HELD", null), "INITIATED", "Funds reserved in HELD bucket",
                "PaymentFundsHeld", "{\"paymentId\":" + saved.id() + "}");
        auditAdapter.writeAuditLog(
            request.userId(), "PAYMENT_HOLD", "PAYMENT", saved.id(), "AVAILABLE", "HELD",
            "Reserved " + totalAmount.toPlainString() + " for payment");

        return toResponse(held);
        }

        @Transactional
        public PaymentResponse confirmPayment(String reference) {
        PaymentRecord payment = paymentAdapter.findByReference(reference)
            .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + reference));
        if (!"FUNDS_HELD".equals(payment.state())) {
            if (Set.of("SENT_TO_BILLER", "UNKNOWN", "COMPLETED", "FAILED", "REJECTED", "REFUNDED")
                .contains(payment.state())) {
            return toResponse(payment);
            }
            throw new IllegalStateException("Cannot confirm payment in state: " + payment.state());
        }

        BillerRecord biller = catalogAdapter.findBillerById(payment.billerId())
            .orElseThrow(() -> new ResourceNotFoundException("Biller not found for id: " + payment.billerId()));
        String serviceCode = payment.serviceCode();
        String accountRef = payment.accountRef();

        PaymentRecord sent = paymentAdapter.savePaymentTransitionAndOutbox(
            withState(payment, "SENT_TO_BILLER", null), "FUNDS_HELD", "Dispatched to biller " + biller.code(),
            "PaymentSentToBiller", "{\"paymentId\":" + payment.id() + ",\"biller\":\""
                + biller.code() + "\"}");

        BillerGatewayPort gateway = billerGatewayFactory.forBiller(biller.code());
        BillerPaymentResult result;
        try {
            result = gateway.pay(new BillerPaymentCommand(
                    payment.reference(), biller.code(), serviceCode, accountRef,
                    payment.billNumber(), payment.billAmount()));
        } catch (RuntimeException ex) {
            result = new BillerPaymentResult(BillerPaymentResult.Status.UNKNOWN,
                    null, null, "Biller unavailable: " + ex.getMessage());
        }

        paymentAdapter.logBillerRequest(new BillerRequestRecord(
            null, payment.id(), "OUTBOUND_PAY",
            "{\"biller\":\"" + biller.code() + "\",\"reference\":\"" + reference + "\"}",
                result.status().name(), 0, firstRetryAt(result.status())));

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
        BillerGatewayPort gateway = billerGatewayFactory.forBiller(biller.code());
        BillerPaymentResult result;
        try {
            result = gateway.queryStatus(reference);
        } catch (RuntimeException ex) {
            result = new BillerPaymentResult(BillerPaymentResult.Status.UNKNOWN,
                    null, null, "Biller status unavailable: " + ex.getMessage());
        }

        int retryNumber = (int) paymentAdapter.getBillerRequests(payment.id()).stream()
            .filter(request -> "RETRY_QUERY".equals(request.direction())).count() + 1;

        paymentAdapter.logBillerRequest(new BillerRequestRecord(
                null, payment.id(), "RETRY_QUERY",
                "{\"reference\":\"" + reference + "\"}",
            result.status().name(), retryNumber, followingRetryAt(result.status(), retryNumber)));

        return toResponse(applyBillerResult(payment, result));
    }

    @Transactional
    public PaymentResponse resolveFromReconciliation(String reference, String targetState) {
        PaymentRecord payment = paymentAdapter.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + reference));
        if (!"UNKNOWN".equals(payment.state())) {
            throw new ConflictException("Only UNKNOWN payments can be resolved by reconciliation");
        }
        BillerPaymentResult.Status status = switch (targetState.toUpperCase()) {
            case "COMPLETED" -> BillerPaymentResult.Status.COMPLETED;
            case "FAILED" -> BillerPaymentResult.Status.FAILED;
            default -> throw new IllegalArgumentException("resolvePaymentState must be COMPLETED or FAILED");
        };
        return toResponse(applyBillerResult(payment, new BillerPaymentResult(
                status, payment.reference(), "SETTLEMENT", "Resolved by settlement review")));
    }

    @Transactional
    public PaymentResponse processTopUpNetCallback(String reference, String status) {
        PaymentRecord payment = paymentAdapter.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + reference));
        if (TERMINAL_STATES.contains(payment.state())) {
            return toResponse(payment);
        }
        if (!Set.of("SENT_TO_BILLER", "UNKNOWN").contains(payment.state())) {
            throw new ConflictException("Callback is invalid for payment state: " + payment.state());
        }
        BillerPaymentResult.Status resultStatus = switch (status.toLowerCase()) {
            case "success" -> BillerPaymentResult.Status.COMPLETED;
            case "failed" -> BillerPaymentResult.Status.FAILED;
            default -> throw new IllegalArgumentException("Callback status must be success or failed");
        };
        return toResponse(applyBillerResult(payment, new BillerPaymentResult(
                resultStatus, reference, "CALLBACK", "TopUpNet callback")));
    }

    private PaymentRecord applyBillerResult(PaymentRecord current, BillerPaymentResult result) {
        return switch (result.status()) {
            case COMPLETED -> {
                Long systemWalletId = walletAdapter.findSystemWallet().map(WalletRecord::id).orElse(null);
                walletAdapter.captureHold(current.id(), systemWalletId, current.feeAmount(), null, BigDecimal.ZERO);
                auditAdapter.writeAuditLog(
                        current.userId(), "PAYMENT_COMPLETED", "PAYMENT", current.id(),
                        current.state(), "COMPLETED", "Confirmed by biller");
                PaymentRecord completed = paymentAdapter.savePaymentTransitionAndOutbox(
                        withState(current, "COMPLETED", null), current.state(),
                        "Confirmed by biller", "PaymentCompleted",
                        "{\"paymentId\":" + current.id() + ",\"reference\":\"" + current.reference() + "\"}");
                publishOutcome(completed, "COMPLETED", null);
                yield completed;
            }
            case FAILED -> {
                walletAdapter.releaseHold(current.id());
                auditAdapter.writeAuditLog(
                        current.userId(), "PAYMENT_FAILED", "PAYMENT", current.id(),
                        current.state(), "FAILED", result.errorMessage());
                PaymentRecord failed = paymentAdapter.savePaymentTransitionAndOutbox(
                        withState(current, "FAILED", result.errorMessage()), current.state(),
                        "Failed at biller: " + result.errorMessage(), "PaymentFailed",
                        "{\"paymentId\":" + current.id() + ",\"reference\":\"" + current.reference() + "\"}");
                publishOutcome(failed, "FAILED", result.errorMessage());
                auditAdapter.writeAuditLog(
                    current.userId(), "PAYMENT_REFUNDED", "PAYMENT", current.id(),
                    "FAILED", "REFUNDED", "Held funds released after biller refusal");
                yield paymentAdapter.savePaymentTransitionAndOutbox(
                    withState(failed, "REFUNDED", result.errorMessage()), "FAILED",
                    "Released held funds", "PaymentRefunded",
                    "{\"paymentId\":" + current.id() + ",\"reference\":\"" + current.reference() + "\"}");
            }
            case UNKNOWN -> {
                PaymentRecord unknown = paymentAdapter.savePaymentTransitionAndOutbox(
                    withState(current, "UNKNOWN", result.errorMessage()), current.state(),
                    "Biller timeout/unknown; funds remain held", "PaymentUnknown",
                    "{\"paymentId\":" + current.id() + ",\"reference\":\"" + current.reference() + "\"}");
                publishOutcome(unknown, "UNKNOWN", "Payment is still being processed");
                yield unknown;
            }
            case PENDING_ASYNC -> current;
        };
    }

    private BigDecimal calculateFee(String billerCode, BigDecimal billAmount) {
        Optional<BillerRecord> biller = catalogAdapter.findBillerByCode(billerCode);
        if (biller.isPresent() && catalogAdapter.findActivePromotion(biller.get().id(), LocalDate.now()).isPresent()) {
            return BigDecimal.ZERO.setScale(2);
        }
        if (biller.isPresent()) {
            Optional<com.paylink.adapters.persistence.entity.FeeRuleRecord> configured =
                    catalogAdapter.findFeeRuleByBillerId(biller.get().id());
            if (configured.isPresent()) {
                var rule = configured.get();
                BigDecimal fee = feeStrategyFactory.calculate(
                    rule.type(), billAmount, rule.value(), rule.minFee(), catalogAdapter.getFeeTiers(rule.id()));
                return fee.setScale(2, RoundingMode.HALF_UP);
            }
        }
        if ("TOPUPNET".equalsIgnoreCase(billerCode)) {
            return feeStrategyFactory.calculate("PERCENT", billAmount, TOPUPNET_RATE,
                    TOPUPNET_MIN_FEE, List.of());
        }
        return feeStrategyFactory.calculate(
            "FIXED", billAmount, FIXED_FEE_DEFAULT, BigDecimal.ZERO, List.of());
    }

    private void publishOutcome(PaymentRecord payment, String state, String reason) {
        events.publishEvent(new PaymentOutcomeEvent(
            payment.id(), payment.userId(), payment.reference(), formatMoney(payment.totalAmount()),
            state, reason));
    }

    private long settingLong(String key, long fallback) {
        try {
            return catalogAdapter.getSetting(key).map(Long::parseLong).orElse(fallback);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private BigDecimal settingDecimal(String key, String fallback) {
        try {
            return catalogAdapter.getSetting(key).map(BigDecimal::new).orElse(new BigDecimal(fallback));
        } catch (NumberFormatException ex) {
            return new BigDecimal(fallback);
        }
    }

    private Instant firstRetryAt(BillerPaymentResult.Status status) {
        return isPendingStatus(status) ? Instant.now().plusSeconds(60) : null;
    }

    private Instant followingRetryAt(BillerPaymentResult.Status status, int retryNumber) {
        if (!isPendingStatus(status) || retryNumber >= 3) {
            return null;
        }
        return Instant.now().plusSeconds(retryNumber == 1 ? 300 : 900);
    }

    private boolean isPendingStatus(BillerPaymentResult.Status status) {
        return status == BillerPaymentResult.Status.UNKNOWN || status == BillerPaymentResult.Status.PENDING_ASYNC;
    }

    private PaymentRecord withState(PaymentRecord p, String newState, String failureReason) {
        PaymentState.parse(p.state()).transitionTo(PaymentState.parse(newState));
        return new PaymentRecord(
                p.id(), p.reference(), p.userId(), p.agentId(), p.billerId(),
            p.serviceCode(), p.accountRef(), p.billNumber(), p.billAmount(), p.feeAmount(), p.totalAmount(),
                newState, failureReason, p.version(), p.createdAt(), Instant.now());
    }

    private PaymentResponse toResponse(PaymentRecord p) {
        String billerCode = catalogAdapter.findBillerById(p.billerId())
            .map(BillerRecord::code)
            .orElse(null);
        return new PaymentResponse(
            p.id(), p.reference(), p.userId(), p.agentId(), billerCode,
            p.serviceCode(), p.accountRef(),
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

    private String requestHash(CreatePaymentRequest request) {
        String canonical = String.join("|", String.valueOf(request.userId()), String.valueOf(request.agentId()),
                String.valueOf(request.billerCode()), String.valueOf(request.serviceCode()),
                String.valueOf(request.accountRef()), String.valueOf(request.billNumber()),
                String.valueOf(request.amount()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
