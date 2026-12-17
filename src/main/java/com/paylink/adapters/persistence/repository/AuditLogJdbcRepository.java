package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.AuditLogRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface AuditLogJdbcRepository extends CrudRepository<AuditLogRecord, Long> {
    List<AuditLogRecord> findByEntityTypeAndEntityIdOrderByIdAsc(String entityType, Long entityId);
}
