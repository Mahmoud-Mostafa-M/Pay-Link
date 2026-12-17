package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "wallets", schema = "accounts")
public record WalletRecord(
        @Id Long id,
        Long userId,
        String currency) {
}
