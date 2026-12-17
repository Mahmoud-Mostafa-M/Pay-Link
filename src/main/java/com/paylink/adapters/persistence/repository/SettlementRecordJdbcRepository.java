package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.SettlementRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface SettlementRecordJdbcRepository extends CrudRepository<SettlementRecord, Long> {
    List<SettlementRecord> findByFileId(Long fileId);
}
