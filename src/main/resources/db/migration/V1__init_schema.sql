-- PayLink Initial Schema (matches docs/design/paylink-er-diagram.mermaid)

CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    phone VARCHAR(30) NOT NULL UNIQUE,
    email VARCHAR(160),
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(30) NOT NULL,
    verification_level VARCHAR(30),
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    blocked_until TIMESTAMP WITH TIME ZONE
);

CREATE TABLE wallets (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES users(id),
    currency VARCHAR(10) NOT NULL DEFAULT 'EGP'
);

CREATE TABLE billers (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    service_type VARCHAR(50) NOT NULL,
    protocol VARCHAR(40) NOT NULL,
    min_amount NUMERIC(12, 2) NOT NULL,
    max_amount NUMERIC(12, 2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE biller_input_fields (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL REFERENCES billers(id),
    field_name VARCHAR(60) NOT NULL,
    label VARCHAR(120) NOT NULL,
    validation_regex VARCHAR(255),
    required BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE payments (
    id BIGSERIAL PRIMARY KEY,
    reference VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL REFERENCES users(id),
    agent_id BIGINT REFERENCES users(id),
    biller_id BIGINT NOT NULL REFERENCES billers(id),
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

CREATE TABLE ledger_entries (
    id BIGSERIAL PRIMARY KEY,
    wallet_id BIGINT NOT NULL REFERENCES wallets(id),
    payment_id BIGINT REFERENCES payments(id),
    entry_type VARCHAR(30) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    bucket VARCHAR(20) NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE holds (
    id BIGSERIAL PRIMARY KEY,
    wallet_id BIGINT NOT NULL REFERENCES wallets(id),
    payment_id BIGINT NOT NULL UNIQUE REFERENCES payments(id),
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE topups (
    id BIGSERIAL PRIMARY KEY,
    wallet_id BIGINT NOT NULL REFERENCES wallets(id),
    agent_id BIGINT REFERENCES users(id),
    method VARCHAR(30) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE payment_state_history (
    id BIGSERIAL PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payments(id),
    from_state VARCHAR(30),
    to_state VARCHAR(30) NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE idempotency_keys (
    key VARCHAR(100) PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    payment_id BIGINT NOT NULL REFERENCES payments(id),
    request_hash VARCHAR(128) NOT NULL,
    stored_response TEXT
);

CREATE TABLE biller_requests (
    id BIGSERIAL PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payments(id),
    direction VARCHAR(20) NOT NULL,
    payload TEXT,
    status VARCHAR(30),
    attempt_no INT NOT NULL DEFAULT 1,
    next_retry_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE fee_rules (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL REFERENCES billers(id),
    type VARCHAR(30) NOT NULL,
    value NUMERIC(12, 4) NOT NULL,
    min_fee NUMERIC(12, 2) NOT NULL DEFAULT 0.00
);

CREATE TABLE fee_tiers (
    id BIGSERIAL PRIMARY KEY,
    fee_rule_id BIGINT NOT NULL REFERENCES fee_rules(id),
    up_to_amount NUMERIC(12, 2) NOT NULL,
    fee NUMERIC(12, 2) NOT NULL
);

CREATE TABLE promotions (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL REFERENCES billers(id),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL
);

CREATE TABLE app_settings (
    key VARCHAR(100) PRIMARY KEY,
    value VARCHAR(255) NOT NULL
);

CREATE TABLE notification_templates (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(60) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    body TEXT NOT NULL,
    UNIQUE (code, channel)
);

CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    payment_id BIGINT REFERENCES payments(id),
    template_id BIGINT REFERENCES notification_templates(id),
    channel VARCHAR(20) NOT NULL,
    status VARCHAR(30) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(255)
);

CREATE TABLE fraud_events (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    payment_id BIGINT REFERENCES payments(id),
    rule_name VARCHAR(60) NOT NULL,
    result VARCHAR(30) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE settlement_files (
    id BIGSERIAL PRIMARY KEY,
    biller_id BIGINT NOT NULL REFERENCES billers(id),
    file_date DATE NOT NULL,
    filename VARCHAR(255) NOT NULL,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE settlement_records (
    id BIGSERIAL PRIMARY KEY,
    file_id BIGINT NOT NULL REFERENCES settlement_files(id),
    biller_reference VARCHAR(80) NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL
);

CREATE TABLE reconciliation_differences (
    id BIGSERIAL PRIMARY KEY,
    file_id BIGINT NOT NULL REFERENCES settlement_files(id),
    payment_id BIGINT REFERENCES payments(id),
    reviewed_by BIGINT REFERENCES users(id),
    difference_type VARCHAR(40) NOT NULL,
    review_status VARCHAR(30) NOT NULL
);

CREATE TABLE audit_logs (
    id BIGSERIAL PRIMARY KEY,
    actor_id BIGINT REFERENCES users(id),
    action VARCHAR(60) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id BIGINT,
    old_value TEXT,
    new_value TEXT,
    reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE TABLE refund_requests (
    id BIGSERIAL PRIMARY KEY,
    payment_id BIGINT NOT NULL REFERENCES payments(id),
    requested_by BIGINT NOT NULL REFERENCES users(id),
    approved_by BIGINT REFERENCES users(id),
    status VARCHAR(30) NOT NULL,
    reason VARCHAR(255)
);
