package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.NotificationTemplateRecord;
import java.util.Optional;
import org.springframework.data.repository.CrudRepository;

public interface NotificationTemplateJdbcRepository extends CrudRepository<NotificationTemplateRecord, Long> {
    Optional<NotificationTemplateRecord> findByCodeAndChannel(String code, String channel);
}
