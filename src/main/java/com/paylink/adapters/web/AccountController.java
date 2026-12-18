package com.paylink.adapters.web;

import com.paylink.adapters.web.dto.AccountResponse;
import com.paylink.adapters.web.dto.AuditReasonRequest;
import com.paylink.adapters.web.dto.BalanceResponse;
import com.paylink.adapters.web.dto.LedgerEntryResponse;
import com.paylink.adapters.web.dto.RegisterRequest;
import com.paylink.adapters.web.dto.TopUpRequest;
import com.paylink.application.AccountAndWalletService;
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

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountAndWalletService accountAndWalletService;

    public AccountController(AccountAndWalletService accountAndWalletService) {
        this.accountAndWalletService = accountAndWalletService;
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
}
