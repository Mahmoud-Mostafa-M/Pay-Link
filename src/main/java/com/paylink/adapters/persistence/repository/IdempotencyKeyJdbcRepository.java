package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.IdempotencyKeyRecord;
import org.springframework.data.repository.CrudRepository;

public interface IdempotencyKeyJdbcRepository extends CrudRepository<IdempotencyKeyRecord, String> {
}
