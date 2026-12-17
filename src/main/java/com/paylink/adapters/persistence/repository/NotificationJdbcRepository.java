package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.NotificationRecord;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.CrudRepository;

public interface NotificationJdbcRepository extends CrudRepository<NotificationRecord, Long> {
    Optional<NotificationRecord> findByEventIdAndChannel(String eventId, String channel);

    List<NotificationRecord> findByStatusAndAttemptsLessThan(String status, int maxAttempts);
}
