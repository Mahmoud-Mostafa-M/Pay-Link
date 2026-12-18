package com.paylink.adapters.web;

import com.paylink.adapters.web.dto.AccountResponse;
import com.paylink.adapters.web.dto.AuditReasonRequest;
import com.paylink.adapters.web.dto.BalanceResponse;
import com.paylink.adapters.web.dto.LedgerEntryResponse;
import com.paylink.adapters.web.dto.RegisterRequest;
import com.paylink.adapters.web.dto.TopUpRequest;
import com.paylink.application.AccountAndWalletService;
import com.paylink.application.PaymentService;
import com.paylink.adapters.web.dto.PaymentResponse;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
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

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountAndWalletService accountAndWalletService;
    private final PaymentService paymentService;
    private final JdbcTemplate jdbcTemplate;

    public AccountController(
            AccountAndWalletService accountAndWalletService,
            PaymentService paymentService,
            JdbcTemplate jdbcTemplate) {
        this.accountAndWalletService = accountAndWalletService;
        this.paymentService = paymentService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> registerAccount(@RequestBody RegisterRequest request) {
        AccountResponse created = accountAndWalletService.registerAccount(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{userId}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable Long userId) {
        return ResponseEntity.ok(accountAndWalletService.getAccount(userId));
    }

    @PostMapping("/{userId}/verify")
    public ResponseEntity<AccountResponse> verifyAccount(
            @PathVariable Long userId,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId,
            @RequestBody(required = false) AuditReasonRequest request) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(accountAndWalletService.verifyAccount(userId, actorId, reason));
    }

    @PostMapping("/{userId}/block")
    public ResponseEntity<AccountResponse> blockAccount(
            @PathVariable Long userId,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId,
            @RequestBody AuditReasonRequest request) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(accountAndWalletService.blockAccount(userId, actorId, reason));
    }

    @PostMapping("/{userId}/unblock")
    public ResponseEntity<AccountResponse> unblockAccount(
            @PathVariable Long userId,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId,
            @RequestBody AuditReasonRequest request) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(accountAndWalletService.unblockAccount(userId, actorId, reason));
    }

    @GetMapping("/{userId}/wallet")
    public ResponseEntity<BalanceResponse> getWallet(@PathVariable Long userId) {
        return ResponseEntity.ok(accountAndWalletService.getWallet(userId));
    }

    @PostMapping("/{userId}/topup")
    public ResponseEntity<BalanceResponse> topUpWallet(
            @PathVariable Long userId,
            @RequestBody TopUpRequest request) {
        return ResponseEntity.ok(accountAndWalletService.topUpWallet(userId, request));
    }

    @GetMapping("/{userId}/transactions")
    public ResponseEntity<List<LedgerEntryResponse>> listTransactions(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(accountAndWalletService.listTransactions(userId, page, size));
    }

    @GetMapping("/{userId}/payments")
    public ResponseEntity<List<PaymentResponse>> listPayments(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size must be between 1 and 100");
        }
        accountAndWalletService.getAccount(userId);
        List<PaymentResponse> all = paymentService.listPayments(userId, null);
        int from = Math.min(page * size, all.size());
        int to = Math.min(from + size, all.size());
        return ResponseEntity.ok(all.subList(from, to));
    }

    @GetMapping("/{userId}/notifications")
    public ResponseEntity<List<Map<String, Object>>> listNotifications(@PathVariable Long userId) {
        accountAndWalletService.getAccount(userId);
        List<Map<String, Object>> notifications = jdbcTemplate.queryForList(
                "SELECT n.id, n.channel, n.status, n.attempts, COALESCE(t.body, '') AS message "
                        + "FROM notifications.notifications n LEFT JOIN notifications.notification_templates t "
                        + "ON t.id=n.template_id WHERE n.user_id=? ORDER BY n.id DESC", userId);
        return ResponseEntity.ok(notifications);
    }
}
