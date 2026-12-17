# ADR-003: Data Ownership — Module-Owned Schemas in PostgreSQL with Broker-Driven Service Isolation

## Context
PayLink enforces strict financial invariants—most notably that wallet balances are computed exclusively from immutable `ledger_entries` (with `holds` tracking active hold lifecycles), optimistic locking on `payments`, and an immutable `audit_logs` trail. At the same time, `Notifications` and `Reconciliation` evolve into event-driven consumers connected via a Message Broker without performing cross-schema SQL queries.

## Decision
We host all 25 tables in a single PostgreSQL instance (`paylink_db`) partitioned into **9 module-owned schemas**, where each schema has its own database role granted access only to its own tables:

1. **`accounts` (Accounts & Wallet):** `users`, `wallets`, `ledger_entries`, `holds`, `topups` *(ledger entries are the sole source of truth for balances; `holds` tracks hold state transitions)*
2. **`catalog` (Biller Catalog):** `billers`, `biller_input_fields`
3. **`payments` (Payment Processing & Outbox):** `payments`, `payment_state_history`, `idempotency_keys`, `refund_requests`, `outbox_events`
4. **`integrations` (Biller Integration):** `biller_requests`
5. **`fees` (Fees & Commissions):** `fee_rules`, `fee_tiers`, `promotions`, `app_settings`
6. **`fraud` (Fraud Checks):** `fraud_events`
7. **`notifications` (Notification Service):** `notification_templates`, `notifications`
8. **`reconciliation` (Reconciliation Service):** `settlement_files`, `settlement_records`, `reconciliation_differences`, `payment_snapshots`
9. **`audit` (Cross-Cutting Audit):** `audit_logs` *(written exclusively through `AuditLogPort`)*

**Ownership & Boundary Rules:**
- **Inside `PayLink Core`:** Modules interact only through each other's public interfaces (e.g., `Payment Processing` calls `Accounts` to place/capture holds rather than writing to `holds` directly). Cross-schema foreign keys are permitted within the core deployable unit.
- **Extracted Services (`Notifications`, `Reconciliation`):** Hold **no foreign keys** into core schemas (`user_id` and `payment_id` are plain logical reference IDs). They learn about payment outcomes solely via Message Broker events—written atomically via `payments.outbox_events` and deduplicated by `event_id` on consumption—allowing either service to move to its own database later with zero schema changes.

## Options Considered

| Option | Advantages | Trade-offs |
| :--- | :--- | :--- |
| **Module-Owned Schemas in Shared PostgreSQL + Outbox/Broker (Chosen)** | • **Atomic core commits:** Placing a hold (`accounts`), updating `payments`, writing `audit_logs`, and inserting `outbox_events` commit in a single ACID transaction.<br>• **Zero cross-service DB coupling:** `Notifications` and `Reconciliation` own local projections (`payment_snapshots`) and share no FKs with core tables.<br>• **Simple Docker Compose setup:** One PostgreSQL container with per-schema DB roles blocks unauthorized cross-schema queries. | • All schemas share a single PostgreSQL instance (a shared infrastructure failure point).<br>• Eventual consistency between core payment completion and `payment_snapshots` / notification delivery. |
| **Physically Separate Databases (`Core DB`, `Notification DB`, `Reconciliation DB`)** | • Eliminates shared database resource contention and single-instance failure. | • Increases container/migration overhead in `docker-compose.yml` while offering no architectural difference over schema-isolated roles + logical IDs. |
| **Single Flat Schema (Unrestricted Table Access)** | • Easiest initial queries and joins. | • Any module can directly mutate `ledger_entries` or `payments`, risking balance corruption and tight coupling. |

## Consequences
- **Positive:** Guarantees atomic financial transactions and reliable event publishing via the Transactional Outbox while keeping `Notifications` and `Reconciliation` cleanly decoupled and ready for independent extraction.
- **Negative:** Consumers must enforce idempotency (ignoring duplicate `event_id` deliveries from at-least-once outbox relays), and all schemas share one PostgreSQL server instance.