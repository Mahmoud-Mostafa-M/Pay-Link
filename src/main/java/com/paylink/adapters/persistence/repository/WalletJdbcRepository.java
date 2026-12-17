package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.WalletRecord;
import java.util.Optional;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface WalletJdbcRepository extends CrudRepository<WalletRecord, Long> {
    Optional<WalletRecord> findByUserId(Long userId);

    @Query("SELECT * FROM accounts.wallets WHERE user_id = :userId FOR UPDATE")
    Optional<WalletRecord> findByUserIdForUpdate(@Param("userId") Long userId);

    @Query("SELECT * FROM accounts.wallets WHERE id = :walletId FOR UPDATE")
    Optional<WalletRecord> findByIdForUpdate(@Param("walletId") Long walletId);
}
