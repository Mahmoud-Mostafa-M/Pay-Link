package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.OutboxEventRecord;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface OutboxEventJdbcRepository extends CrudRepository<OutboxEventRecord, Long> {

    @Query("SELECT * FROM payments.outbox_events WHERE published_at IS NULL ORDER BY id ASC LIMIT :limit")
    List<OutboxEventRecord> findUnpublished(@Param("limit") int limit);

    @Modifying
    @Query("UPDATE payments.outbox_events SET published_at = :publishedAt WHERE id = :id")
    void markPublished(@Param("id") Long id, @Param("publishedAt") Instant publishedAt);
}
