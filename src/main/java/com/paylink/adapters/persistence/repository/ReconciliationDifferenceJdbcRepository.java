package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.ReconciliationDifferenceRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface ReconciliationDifferenceJdbcRepository extends CrudRepository<ReconciliationDifferenceRecord, Long> {
    List<ReconciliationDifferenceRecord> findByReviewStatus(String reviewStatus);
}
