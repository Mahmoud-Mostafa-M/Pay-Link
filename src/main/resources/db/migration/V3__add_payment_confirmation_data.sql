ALTER TABLE payments.payments
    ADD COLUMN service_code VARCHAR(80),
    ADD COLUMN account_ref VARCHAR(120);
