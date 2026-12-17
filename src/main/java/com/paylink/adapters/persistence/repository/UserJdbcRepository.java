package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.UserRecord;
import java.util.Optional;
import org.springframework.data.repository.CrudRepository;

public interface UserJdbcRepository extends CrudRepository<UserRecord, Long> {
    Optional<UserRecord> findByPhone(String phone);

    Optional<UserRecord> findFirstByRole(String role);
}
