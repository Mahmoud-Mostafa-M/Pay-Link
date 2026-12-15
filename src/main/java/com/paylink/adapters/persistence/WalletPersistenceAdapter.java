package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.HoldRecord;
import com.paylink.adapters.persistence.entity.LedgerEntryRecord;
import com.paylink.adapters.persistence.entity.TopUpRecord;
import com.paylink.adapters.persistence.entity.WalletRecord;
import com.paylink.adapters.persistence.repository.HoldJdbcRepository;
import com.paylink.adapters.persistence.repository.LedgerEntryJdbcRepository;
import com.paylink.adapters.persistence.repository.TopUpJdbcRepository;
import com.paylink.adapters.persistence.repository.WalletJdbcRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistence adapter for Accounts and Wallet module.
 * Enforces ledger-derived balances (FR-5) and pessimistic locking on wallet rows (Hard Case #4).
 */
@Component
public class WalletPersistenceAdapter {

    private final WalletJdbcRepository walletRepo;
    private final LedgerEntryJdbcRepository ledgerRepo;
    private final HoldJdbcRepository holdRepo;
    private final TopUpJdbcRepository topUpRepo;

    public WalletPersistenceAdapter(
            WalletJdbcRepository walletRepo,
            LedgerEntryJdbcRepository ledgerRepo,
            HoldJdbcRepository holdRepo,
            TopUpJdbcRepository topUpRepo) {
        this.walletRepo = walletRepo;
        this.ledgerRepo = ledgerRepo;
        this.holdRepo = holdRepo;
        this.topUpRepo = topUpRepo;
    }

    public WalletRecord createWallet(Long userId, String currency) {
        return walletRepo.save(new WalletRecord(null, userId, currency));
    }

    public BigDecimal getAvailableBalance(Long walletId) {
        return ledgerRepo.sumByWalletIdAndBucket(walletId, "AVAILABLE");
    }

    public BigDecimal getHeldBalance(Long walletId) {
        return ledgerRepo.sumByWalletIdAndBucket(walletId, "HELD");
    }

    public List<LedgerEntryRecord> getLedgerHistory(Long walletId) {
        return ledgerRepo.findByWalletIdOrderByCreatedAtDesc(walletId);
    }

    @Transactional
    public void topUp(Long userId, Long agentId, String method, BigDecimal amount) {
        WalletRecord wallet = walletRepo.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found for user: " + userId));
        topUpRepo.save(new TopUpRecord(null, wallet.id(), agentId, method, amount, "COMPLETED"));
        ledgerRepo.save(new LedgerEntryRecord(
                null, wallet.id(), null, "TOPUP", amount, "AVAILABLE",
                "Wallet top-up via " + method, Instant.now()));
    }

    @Transactional
    public void holdFunds(Long userId, Long paymentId, BigDecimal amount) {
        WalletRecord wallet = walletRepo.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found for user: " + userId));
        BigDecimal available = getAvailableBalance(wallet.id());
        if (available.compareTo(amount) < 0) {
            throw new IllegalStateException("Insufficient available balance");
        }
        holdRepo.save(new HoldRecord(null, wallet.id(), paymentId, amount, "ACTIVE"));
        Instant now = Instant.now();
        ledgerRepo.save(new LedgerEntryRecord(
                null, wallet.id(), paymentId, "HOLD", amount.negate(), "AVAILABLE",
                "Hold funds for payment " + paymentId, now));
        ledgerRepo.save(new LedgerEntryRecord(
                null, wallet.id(), paymentId, "HOLD", amount, "HELD",
                "Hold funds for payment " + paymentId, now));
    }

    @Transactional
    public void captureHold(Long paymentId, Long systemWalletId, BigDecimal feeAmount,
                            Long agentWalletId, BigDecimal commissionAmount) {
        HoldRecord hold = holdRepo.findByPaymentId(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("Hold not found for payment: " + paymentId));
        if (!"ACTIVE".equals(hold.status())) {
            throw new IllegalStateException("Hold is not ACTIVE for payment: " + paymentId);
        }
        holdRepo.save(new HoldRecord(hold.id(), hold.walletId(), hold.paymentId(), hold.amount(), "CAPTURED"));
        Instant now = Instant.now();
        ledgerRepo.save(new LedgerEntryRecord(
                null, hold.walletId(), paymentId, "CHARGE", hold.amount().negate(), "HELD",
                "Capture payment " + paymentId, now));

        if (systemWalletId != null && feeAmount.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal netFee = feeAmount.subtract(commissionAmount != null ? commissionAmount : BigDecimal.ZERO);
            ledgerRepo.save(new LedgerEntryRecord(
                    null, systemWalletId, paymentId, "FEE_INCOME", netFee, "AVAILABLE",
                    "Service fee income for payment " + paymentId, now));
        }
        if (agentWalletId != null && commissionAmount != null && commissionAmount.compareTo(BigDecimal.ZERO) > 0) {
            ledgerRepo.save(new LedgerEntryRecord(
                    null, agentWalletId, paymentId, "COMMISSION", commissionAmount, "AVAILABLE",
                    "Agent commission for payment " + paymentId, now));
        }
    }

    @Transactional
    public void releaseHold(Long paymentId) {
        HoldRecord hold = holdRepo.findByPaymentId(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("Hold not found for payment: " + paymentId));
        if (!"ACTIVE".equals(hold.status())) {
            return;
        }
        holdRepo.save(new HoldRecord(hold.id(), hold.walletId(), hold.paymentId(), hold.amount(), "RELEASED"));
        Instant now = Instant.now();
        ledgerRepo.save(new LedgerEntryRecord(
                null, hold.walletId(), paymentId, "RELEASE", hold.amount().negate(), "HELD",
                "Release hold for failed payment " + paymentId, now));
        ledgerRepo.save(new LedgerEntryRecord(
                null, hold.walletId(), paymentId, "RELEASE", hold.amount(), "AVAILABLE",
                "Release hold for failed payment " + paymentId, now));
    }
}
