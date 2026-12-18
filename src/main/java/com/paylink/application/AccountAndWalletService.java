package com.paylink.application;

import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.WalletPersistenceAdapter;
import com.paylink.adapters.persistence.entity.LedgerEntryRecord;
import com.paylink.adapters.persistence.entity.UserRecord;
import com.paylink.adapters.persistence.entity.WalletRecord;
import com.paylink.adapters.web.dto.AccountResponse;
import com.paylink.adapters.web.dto.BalanceResponse;
import com.paylink.adapters.web.dto.LedgerEntryResponse;
import com.paylink.adapters.web.dto.RegisterRequest;
import com.paylink.adapters.web.dto.TopUpRequest;
import com.paylink.adapters.web.exception.ConflictException;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountAndWalletService {

    private static final Set<String> ALLOWED_ROLES = Set.of("CUSTOMER", "AGENT", "ADMIN", "SUPPORT");
    private static final Set<String> ALLOWED_TOPUP_METHODS = Set.of("CARD", "AGENT_CASH");

    private final WalletPersistenceAdapter walletAdapter;
    private final NotificationAndReconciliationPersistenceAdapter auditAdapter;

    public AccountAndWalletService(
            WalletPersistenceAdapter walletAdapter,
            NotificationAndReconciliationPersistenceAdapter auditAdapter) {
        this.walletAdapter = walletAdapter;
        this.auditAdapter = auditAdapter;
    }

    @Transactional
    public AccountResponse registerAccount(RegisterRequest request) {
        if (request == null || isBlank(request.name()) || isBlank(request.phone()) || isBlank(request.role())) {
            throw new IllegalArgumentException("name, phone, and role are required");
        }
        String role = request.role().trim().toUpperCase();
        if (!ALLOWED_ROLES.contains(role)) {
            throw new IllegalArgumentException("Invalid role: " + request.role());
        }
        if (walletAdapter.findUserByPhone(request.phone().trim()).isPresent()) {
            throw new ConflictException("Phone number already registered: " + request.phone());
        }

        boolean createWallet = "CUSTOMER".equals(role) || "AGENT".equals(role);
        String verificationLevel = createWallet ? "BASIC" : null;
        String placeholderEmail = request.phone().trim() + "@paylink.local";

        UserRecord newUser = new UserRecord(
                null,
                request.name().trim(),
                request.phone().trim(),
                placeholderEmail,
                "PLACEHOLDER_HASH",
                role,
                verificationLevel,
                "ACTIVE",
                null);

        UserRecord saved = walletAdapter.registerAccount(newUser, createWallet);
        return toAccountResponse(saved, createWallet);
    }

    public AccountResponse getAccount(Long userId) {
        UserRecord user = walletAdapter.findUserById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + userId));
        boolean hasWallet = walletAdapter.findWalletByUserId(userId).isPresent();
        return toAccountResponse(user, hasWallet);
    }

    @Transactional
    public AccountResponse verifyAccount(Long userId, Long actorId, String reason) {
        UserRecord user = walletAdapter.findUserById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + userId));
        String oldLevel = user.verificationLevel();
        UserRecord updated = new UserRecord(
                user.id(),
                user.name(),
                user.phone(),
                user.email(),
                user.passwordHash(),
                user.role(),
                "VERIFIED",
                user.status(),
                user.blockedUntil());
        UserRecord saved = walletAdapter.saveUser(updated);

        Long resolvedActor = actorId != null ? actorId : userId;
        String auditReason = isBlank(reason) ? "Account upgraded to VERIFIED" : reason.trim();
        auditAdapter.writeAuditLog(
                resolvedActor, "VERIFY_ACCOUNT", "ACCOUNT", userId, oldLevel, "VERIFIED", auditReason);

        boolean hasWallet = walletAdapter.findWalletByUserId(userId).isPresent();
        return toAccountResponse(saved, hasWallet);
    }

    /**
     * Manually blocks an account (FR-21). Requires a non-blank audit reason.
     */
    @Transactional
    public AccountResponse blockAccount(Long userId, Long actorId, String reason) {
        if (isBlank(reason)) {
            throw new IllegalArgumentException("reason is required to block an account");
        }
        UserRecord user = walletAdapter.findUserById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + userId));
        String oldStatus = user.status();

        UserRecord updated = new UserRecord(
                user.id(),
                user.name(),
                user.phone(),
                user.email(),
                user.passwordHash(),
                user.role(),
                user.verificationLevel(),
                "BLOCKED",
                null);
        UserRecord saved = walletAdapter.saveUser(updated);

        Long resolvedActor = actorId != null ? actorId : userId;
        auditAdapter.writeAuditLog(
                resolvedActor, "BLOCK_ACCOUNT", "ACCOUNT", userId, oldStatus, "BLOCKED", reason.trim());

        boolean hasWallet = walletAdapter.findWalletByUserId(userId).isPresent();
        return toAccountResponse(saved, hasWallet);
    }

    /**
     * Manually unblocks an account (FR-21), clearing both BLOCKED status and any temporary blockedUntil.
     * Requires a non-blank audit reason.
     */
    @Transactional
    public AccountResponse unblockAccount(Long userId, Long actorId, String reason) {
        if (isBlank(reason)) {
            throw new IllegalArgumentException("reason is required to unblock an account");
        }
        UserRecord user = walletAdapter.findUserById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + userId));
        String oldStatus = user.status();

        UserRecord updated = new UserRecord(
                user.id(),
                user.name(),
                user.phone(),
                user.email(),
                user.passwordHash(),
                user.role(),
                user.verificationLevel(),
                "ACTIVE",
                null);
        UserRecord saved = walletAdapter.saveUser(updated);

        Long resolvedActor = actorId != null ? actorId : userId;
        auditAdapter.writeAuditLog(
                resolvedActor, "UNBLOCK_ACCOUNT", "ACCOUNT", userId, oldStatus, "ACTIVE", reason.trim());

        boolean hasWallet = walletAdapter.findWalletByUserId(userId).isPresent();
        return toAccountResponse(saved, hasWallet);
    }

    public BalanceResponse getWallet(Long userId) {
        WalletRecord wallet = walletAdapter.findWalletByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user: " + userId));
        BigDecimal available = walletAdapter.getAvailableBalance(wallet.id());
        BigDecimal held = walletAdapter.getHeldBalance(wallet.id());
        return new BalanceResponse(formatMoney(available), formatMoney(held));
    }

    @Transactional
    public BalanceResponse topUpWallet(Long userId, TopUpRequest request) {
        if (request == null || isBlank(request.amount()) || isBlank(request.method())) {
            throw new IllegalArgumentException("amount and method are required");
        }
        String method = request.method().trim().toUpperCase();
        if (!ALLOWED_TOPUP_METHODS.contains(method)) {
            throw new IllegalArgumentException("Invalid top-up method: " + request.method());
        }
        BigDecimal amount = parseMoney(request.amount());
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Top-up amount must be greater than zero");
        }
        if (walletAdapter.findWalletByUserId(userId).isEmpty()) {
            throw new ResourceNotFoundException("Wallet not found for user: " + userId);
        }

        walletAdapter.topUp(userId, request.agentId(), method, amount);
        auditAdapter.writeAuditLog(
            userId, "WALLET_TOPUP", "WALLET", userId, "", amount.toPlainString(), "Top-up via " + method);
        return getWallet(userId);
    }

    public List<LedgerEntryResponse> listTransactions(Long userId, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }
        WalletRecord wallet = walletAdapter.findWalletByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found for user: " + userId));

        List<LedgerEntryRecord> all = walletAdapter.getLedgerHistory(wallet.id()).stream()
                .sorted(Comparator.comparing(
							LedgerEntryRecord::createdAt,
							Comparator.nullsLast(Comparator.naturalOrder()))
                        .reversed()
                        .thenComparing(LedgerEntryRecord::id,
							Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        int fromIndex = page * size;
        if (fromIndex >= all.size()) {
            return Collections.emptyList();
        }
        int toIndex = Math.min(fromIndex + size, all.size());
        return all.subList(fromIndex, toIndex).stream()
                .map(entry -> new LedgerEntryResponse(
                        entry.id(),
                        entry.paymentId(),
                        entry.entryType(),
                        entry.bucket(),
                        formatMoney(entry.amount()),
                        entry.reason(),
                        entry.createdAt()))
                .toList();
    }

    private AccountResponse toAccountResponse(UserRecord user, boolean hasWallet) {
        boolean blocked = "BLOCKED".equalsIgnoreCase(user.status())
                || (user.blockedUntil() != null && user.blockedUntil().isAfter(Instant.now()));
        return new AccountResponse(
                user.id(),
                user.name(),
                user.phone(),
                user.role(),
                user.verificationLevel(),
                hasWallet,
                blocked);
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
