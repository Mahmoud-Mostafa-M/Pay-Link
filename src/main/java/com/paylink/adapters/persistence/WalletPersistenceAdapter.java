package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.HoldRecord;
import com.paylink.adapters.persistence.entity.LedgerEntryRecord;
import com.paylink.adapters.persistence.entity.TopupRecord;
import com.paylink.adapters.persistence.entity.UserRecord;
import com.paylink.adapters.persistence.entity.WalletRecord;
import com.paylink.adapters.persistence.repository.HoldJdbcRepository;
import com.paylink.adapters.persistence.repository.LedgerEntryJdbcRepository;
import com.paylink.adapters.persistence.repository.TopupJdbcRepository;
import com.paylink.adapters.persistence.repository.UserJdbcRepository;
import com.paylink.adapters.persistence.repository.WalletJdbcRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistence adapter for the `accounts` module schema.
 * Enforces FR-5: balances are never stored as mutable columns; they are derived exclusively
 * from summing immutable `accounts.ledger_entries` rows.
 */
@Component
public class WalletPersistenceAdapter {

    private final UserJdbcRepository userRepo;
    private final WalletJdbcRepository walletRepo;
    private final LedgerEntryJdbcRepository ledgerRepo;
    private final HoldJdbcRepository holdRepo;
    private final TopupJdbcRepository topupRepo;

    public WalletPersistenceAdapter(
            UserJdbcRepository userRepo,
            WalletJdbcRepository walletRepo,
            LedgerEntryJdbcRepository ledgerRepo,
            HoldJdbcRepository holdRepo,
            TopupJdbcRepository topupRepo) {
        this.userRepo = userRepo;
        this.walletRepo = walletRepo;
        this.ledgerRepo = ledgerRepo;
        this.holdRepo = holdRepo;
        this.topupRepo = topupRepo;
    }

    @Transactional
    public UserRecord registerAccount(UserRecord user, boolean createWallet) {
        UserRecord savedUser = userRepo.save(user);
        if (createWallet) {
            walletRepo.save(new WalletRecord(null, savedUser.id(), "EGP"));
        }
        return savedUser;
    }

    public Optional<UserRecord> findUserById(Long userId) {
        return userRepo.findById(userId);
    }

    public Optional<WalletRecord> findWalletByUserId(Long userId) {
        return walletRepo.findByUserId(userId);
    }

    public Optional<WalletRecord> findSystemWallet() {
        return userRepo.findFirstByRole("SYSTEM")
                .flatMap(sysUser -> walletRepo.findByUserId(sysUser.id()));
    }

    public BigDecimal getAvailableBalance(Long walletId) {
        return ledgerRepo.sumByWalletIdAndBucket(walletId, "AVAILABLE");
    }

    public BigDecimal getHeldBalance(Long walletId) {
        return ledgerRepo.sumByWalletIdAndBucket(walletId, "HELD");
    }

    public List<LedgerEntryRecord> getLedgerHistory(Long walletId) {
        return ledgerRepo.findByWalletIdOrderByCreatedAtAsc(walletId);
    }

    @Transactional
    public TopupRecord topUp(Long userId, Long agentId, String method, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Top-up amount must be greater than zero");
        }
        WalletRecord wallet = walletRepo.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found for user: " + userId));

        TopupRecord topup = topupRepo.save(
                new TopupRecord(null, wallet.id(), agentId, method, amount, "COMPLETED"));

        ledgerRepo.save(new LedgerEntryRecord(
                null, wallet.id(), null, "TOPUP", amount, "AVAILABLE",
                "Top-up via " + method, Instant.now()));

        return topup;
    }

    /**
     * Reserves funds atomically under a row-level `SELECT ... FOR UPDATE` lock on the wallet,
     * preventing concurrent payments from overdrawing the available balance (Hard Case #4).
     */
    @Transactional
    public HoldRecord holdFunds(Long userId, Long paymentId, BigDecimal amount) {
        return tryHoldFunds(userId, paymentId, amount)
                .orElseThrow(() -> new IllegalStateException("Insufficient available funds"));
    }

    /** Holds funds when available; insufficiency is returned without poisoning an enclosing transaction. */
    @Transactional
    public Optional<HoldRecord> tryHoldFunds(Long userId, Long paymentId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Hold amount must be positive");
        }
        WalletRecord wallet = walletRepo.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found for user: " + userId));

        BigDecimal available = getAvailableBalance(wallet.id());
        if (available.compareTo(amount) < 0) {
            return Optional.empty();
        }

        Instant now = Instant.now();
        ledgerRepo.save(new LedgerEntryRecord(
                null, wallet.id(), paymentId, "HOLD", amount.negate(), "AVAILABLE",
                "Reserve funds for payment", now));
        ledgerRepo.save(new LedgerEntryRecord(
                null, wallet.id(), paymentId, "HOLD", amount, "HELD",
                "Reserve funds for payment", now));

        return Optional.of(holdRepo.save(new HoldRecord(null, wallet.id(), paymentId, amount, "ACTIVE")));
    }

    /**
     * Converts an ACTIVE hold into final settlement charges and splits fee income / agent commission.
     */
    @Transactional
    public void captureHold(
            Long paymentId,
            Long systemWalletId,
            BigDecimal feeAmount,
            Long agentWalletId,
            BigDecimal agentCommission) {
        HoldRecord hold = holdRepo.findByPaymentIdForUpdate(paymentId)
                .orElseThrow(() -> new IllegalStateException("No hold found for payment: " + paymentId));

        if (!"ACTIVE".equals(hold.status())) {
            return;
        }

        Instant now = Instant.now();
        ledgerRepo.save(new LedgerEntryRecord(
                null, hold.walletId(), paymentId, "CHARGE", hold.amount().negate(), "HELD",
                "Payment confirmed by biller", now));

        if (feeAmount != null && feeAmount.compareTo(BigDecimal.ZERO) > 0 && systemWalletId != null) {
            BigDecimal commission = (agentCommission != null && agentWalletId != null)
                    ? agentCommission : BigDecimal.ZERO;
            BigDecimal netSystemFee = feeAmount.subtract(commission);

            if (netSystemFee.compareTo(BigDecimal.ZERO) > 0) {
                ledgerRepo.save(new LedgerEntryRecord(
                        null, systemWalletId, paymentId, "FEE_INCOME", netSystemFee, "AVAILABLE",
                        "Service fee income", now));
            }
            if (commission.compareTo(BigDecimal.ZERO) > 0 && agentWalletId != null) {
                ledgerRepo.save(new LedgerEntryRecord(
                        null, agentWalletId, paymentId, "COMMISSION", commission, "AVAILABLE",
                        "Agent commission (40%)", now));
            }
        }

        holdRepo.save(new HoldRecord(hold.id(), hold.walletId(), hold.paymentId(), hold.amount(), "CAPTURED"));
    }

    /**
     * Idempotently releases an ACTIVE hold back to AVAILABLE funds (used when a payment fails).
     */
    @Transactional
    public void releaseHold(Long paymentId) {
        HoldRecord hold = holdRepo.findByPaymentIdForUpdate(paymentId)
                .orElseThrow(() -> new IllegalStateException("No hold found for payment: " + paymentId));

        if (!"ACTIVE".equals(hold.status())) {
            return;
        }

        Instant now = Instant.now();
        ledgerRepo.save(new LedgerEntryRecord(
                null, hold.walletId(), paymentId, "RELEASE", hold.amount().negate(), "HELD",
                "Release hold on failed payment", now));
        ledgerRepo.save(new LedgerEntryRecord(
                null, hold.walletId(), paymentId, "RELEASE", hold.amount(), "AVAILABLE",
                "Release hold on failed payment", now));

        holdRepo.save(new HoldRecord(hold.id(), hold.walletId(), hold.paymentId(), hold.amount(), "RELEASED"));
    }

	@Transactional
	public UserRecord saveUser(UserRecord user) {
		return userRepo.save(user);
	}

	public Optional<UserRecord> findUserByPhone(String phone) {
		return userRepo.findByPhone(phone);
	}
}
