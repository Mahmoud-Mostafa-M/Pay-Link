package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.NotificationRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface NotificationJdbcRepository extends CrudRepository<NotificationRecord, Long> {
    List<NotificationRecord> findByUserId(Long userId);
    List<NotificationRecord> findByStatusAndAttemptsLessThan(String status, int maxAttempts);
}
