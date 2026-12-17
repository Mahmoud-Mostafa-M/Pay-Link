-- V2__seed_defaults.sql
-- Seeds SYSTEM account/wallet, default app_settings, and notification templates

INSERT INTO accounts.users (name, phone, email, password_hash, role, verification_level, status)
VALUES ('PayLink System', '00000000000', 'system@paylink.eg', 'SYSTEM_LOCKED', 'SYSTEM', 'VERIFIED', 'ACTIVE');

INSERT INTO accounts.wallets (user_id, currency)
SELECT id, 'EGP' FROM accounts.users WHERE role = 'SYSTEM';

INSERT INTO fees.app_settings (key, value) VALUES
    ('daily_limit.basic', '5000.00'),
    ('daily_limit.verified', '30000.00'),
    ('agent.commission.rate', '0.40'),
    ('biller.timeout.seconds', '10'),
    ('fraud.velocity.max_payments', '5'),
    ('fraud.velocity.window_seconds', '60');
