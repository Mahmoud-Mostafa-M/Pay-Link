-- V1__init_module_schemas.sql
-- Implements ADR-003 (9 Module-Owned Schemas) & docs/design/paylink-er-diagram.mermaid

CREATE SCHEMA IF NOT EXISTS accounts;
CREATE SCHEMA IF NOT EXISTS catalog;
CREATE SCHEMA IF NOT EXISTS payments;
CREATE SCHEMA IF NOT EXISTS integrations;
CREATE SCHEMA IF NOT EXISTS fees;
CREATE SCHEMA IF NOT EXISTS fraud;
CREATE SCHEMA IF NOT EXISTS notifications;
CREATE SCHEMA IF NOT EXISTS reconciliation;
CREATE SCHEMA IF NOT EXISTS audit;

-- ============================================================================
-- 1. ACCOUNTS & WALLET SCHEMA
-- ============================================================================
CREATE TABLE accounts.users (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(30) NOT NULL UNIQUE,
    email VARCHAR(160),
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(30) NOT NULL,
    verification_level VARCHAR(30) NOT NULL DEFAULT 'BASIC',
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    blocked_until TIMESTAMP WITH TIME ZONE
);

CREATE TABLE accounts.wallets (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES accounts.users(id),
    currency VARCHAR(10) NOT NULL DEFAULT 'EGP'
);

CREATE TABLE accounts.ledger_entries (
    id BIGSERIAL PRIMARY KEY,
    wallet_id BIGINT NOT NULL REFERENCES accounts.wallets(id),
    payment_id BIGINT,
    entry_type VARCHAR(30) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    bucket VARCHAR(20) NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE accounts.holds (
    id BIGSERIAL PRIMARY KEY,
    wallet_id BIGINT NOT NULL REFERENCES accounts.wallets(id),
    payment_id BIGINT NOT NULL UNIQUE,
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE accounts.topups (
    id BIGSERIAL PRIMARY KEY,
    wallet_id BIGINT NOT NULL REFERENCES accounts.wallets(id),
    agent_id BIGINT REFERENCES accounts.users(id),
    method VARCHAR(30) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL
);

-- ============================================================================
-- 2. BILLER CATALOG SCHEMA
-- ============================================================================
CREATE TABLE catalog.billers (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    service_type VARCHAR(50) NOT NULL,
    protocol VARCHAR(40) NOT NULL,
    min_amount NUMERIC(12, 2) NOT NULL,
    max_amount NUMERIC(12, 2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE catalog.biller_input_fields (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL REFERENCES catalog.billers(id),
    field_name VARCHAR(60) NOT NULL,
    label VARCHAR(120) NOT NULL,
    validation_regex VARCHAR(255),
    required BOOLEAN NOT NULL DEFAULT TRUE
);

-- ============================================================================
-- 3. PAYMENT PROCESSING & OUTBOX SCHEMA
-- ============================================================================
CREATE TABLE payments.payments (
    id BIGSERIAL PRIMARY KEY,
    reference VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES accounts.users(id),
    agent_id BIGINT REFERENCES accounts.users(id),
    biller_id BIGINT NOT NULL REFERENCES catalog.billers(id),
    bill_number VARCHAR(80),
    bill_amount NUMERIC(12, 2) NOT NULL,
    fee_amount NUMERIC(12, 2) NOT NULL,
    total_amount NUMERIC(12, 2) NOT NULL,
    state VARCHAR(30) NOT NULL,
    failure_reason VARCHAR(255),
    version INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE payments.payment_state_history (
    id BIGSERIAL PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payments.payments(id),
    from_state VARCHAR(30),
    to_state VARCHAR(30) NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE payments.idempotency_keys (
    user_id BIGINT NOT NULL REFERENCES accounts.users(id),
    key VARCHAR(100) NOT NULL,
    payment_id BIGINT NOT NULL REFERENCES payments.payments(id),
    request_hash VARCHAR(128) NOT NULL,
    stored_response TEXT,
    PRIMARY KEY (user_id, key)
);

CREATE TABLE payments.refund_requests (
    id BIGSERIAL PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payments.payments(id),
    requested_by BIGINT NOT NULL REFERENCES accounts.users(id),
    approved_by BIGINT REFERENCES accounts.users(id),
    status VARCHAR(30) NOT NULL,
    reason VARCHAR(255)
);

CREATE TABLE payments.outbox_events (
    id BIGSERIAL PRIMARY KEY,
    aggregate_type VARCHAR(60) NOT NULL,
    aggregate_id BIGINT NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    published_at TIMESTAMP WITH TIME ZONE
);

-- ============================================================================
-- 4. BILLER INTEGRATION SCHEMA
-- ============================================================================
CREATE TABLE integrations.biller_requests (
    id BIGSERIAL PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payments.payments(id),
    direction VARCHAR(20) NOT NULL,
    payload TEXT,
    status VARCHAR(30),
    attempt_no INT NOT NULL DEFAULT 1,
    next_retry_at TIMESTAMP WITH TIME ZONE
);

-- ============================================================================
-- 5. FEES & COMMISSIONS SCHEMA
-- ============================================================================
CREATE TABLE fees.fee_rules (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL REFERENCES catalog.billers(id),
    type VARCHAR(30) NOT NULL,
    value NUMERIC(12, 4) NOT NULL,
    min_fee NUMERIC(12, 2) NOT NULL DEFAULT 0.00
);

CREATE TABLE fees.fee_tiers (
    id BIGSERIAL PRIMARY KEY,
    fee_rule_id BIGINT NOT NULL REFERENCES fees.fee_rules(id),
    up_to_amount NUMERIC(12, 2) NOT NULL,
    fee NUMERIC(12, 2) NOT NULL
);

CREATE TABLE fees.promotions (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL REFERENCES catalog.billers(id),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL
);

CREATE TABLE fees.app_settings (
    key VARCHAR(100) PRIMARY KEY,
    value VARCHAR(255) NOT NULL
);

-- ============================================================================
-- 6. FRAUD CHECKS SCHEMA
-- ============================================================================
CREATE TABLE fraud.fraud_events (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES accounts.users(id),
    payment_id BIGINT REFERENCES payments.payments(id),
    rule_name VARCHAR(60) NOT NULL,
    result VARCHAR(30) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 7. NOTIFICATIONS SCHEMA (Logical refs only, no FKs to core schemas)
-- ============================================================================
CREATE TABLE notifications.notification_templates (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(60) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    body TEXT NOT NULL,
    UNIQUE (code, channel)
);

CREATE TABLE notifications.notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    payment_id BIGINT,
    template_id BIGINT REFERENCES notifications.notification_templates(id),
    event_id VARCHAR(100) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    status VARCHAR(30) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(255),
    UNIQUE (event_id, channel)
);

-- ============================================================================
-- 8. RECONCILIATION SCHEMA (Logical refs only, no FKs to core schemas)
-- ============================================================================
CREATE TABLE reconciliation.payment_snapshots (
    payment_id BIGINT PRIMARY KEY,
    version INT NOT NULL,
    biller_reference VARCHAR(64) NOT NULL,
    biller_id BIGINT NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    state VARCHAR(30) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE reconciliation.settlement_files (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL,
    file_date DATE NOT NULL,
    filename VARCHAR(255) NOT NULL,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE reconciliation.settlement_records (
    id BIGSERIAL PRIMARY KEY,
    file_id BIGINT NOT NULL REFERENCES reconciliation.settlement_files(id),
    biller_reference VARCHAR(80) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE reconciliation.reconciliation_differences (
    id BIGSERIAL PRIMARY KEY,
    file_id BIGINT NOT NULL REFERENCES reconciliation.settlement_files(id),
    payment_id BIGINT,
    reviewed_by BIGINT,
    difference_type VARCHAR(40) NOT NULL,
    review_status VARCHAR(30) NOT NULL
);

-- ============================================================================
-- 9. AUDIT SCHEMA (Logical actor_id ref, no FK)
-- ============================================================================
CREATE TABLE audit.audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_id BIGINT,
    action VARCHAR(60) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id BIGINT,
    old_value TEXT,
    new_value TEXT,
    reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
