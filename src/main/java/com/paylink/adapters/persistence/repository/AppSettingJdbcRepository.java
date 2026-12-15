package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.AppSettingRecord;
import org.springframework.data.repository.CrudRepository;

public interface AppSettingJdbcRepository extends CrudRepository<AppSettingRecord, String> {
}
