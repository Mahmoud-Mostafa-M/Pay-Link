package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.SettlementRecordRow;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface SettlementRecordJdbcRepository extends CrudRepository<SettlementRecordRow, Long> {
    List<SettlementRecordRow> findByFileId(Long fileId);
}
