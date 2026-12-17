package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.LedgerEntryRecord;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryJdbcRepository extends CrudRepository<LedgerEntryRecord, Long> {

    @Query("SELECT COALESCE(SUM(amount), 0.00) FROM accounts.ledger_entries "
            + "WHERE wallet_id = :walletId AND bucket = :bucket")
    BigDecimal sumByWalletIdAndBucket(@Param("walletId") Long walletId, @Param("bucket") String bucket);

    @Query("SELECT * FROM accounts.ledger_entries WHERE wallet_id = :walletId ORDER BY created_at ASC, id ASC")
    List<LedgerEntryRecord> findByWalletIdOrderByCreatedAtAsc(@Param("walletId") Long walletId);
}
