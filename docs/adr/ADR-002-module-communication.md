# ADR-002: Module Communication — Sync Core + Messaging / Pub-Sub Broker

## Context
Customer payments require immediate synchronous validation (fraud rules, balance checks, holding funds, and idempotency responses), whereas downstream tasks—sending SMS/email/push receipts (with up to 3 retries) and reconciling nightly biller settlement files—must not block or fail a completed payment if an external provider is down.

## Decision
We combine two communication styles:
1. **Synchronous In-Process Method Calls (via Inbound/Outbound Ports)** inside `PayLink Core` for `Payment Processing`, `Fraud Checks`, `Fees & Commissions`, and `Accounts & Wallet` so funds are held and ledger entries commit atomically.
2. **Messaging & Publish-Subscribe via a Message Broker** (fed by a **Transactional Outbox** in `Core DB`) for decoupled modules:
   - **Publish-Subscribe (`payment.events` topic):** `Payment Processing` publishes `PaymentCompleted` and `PaymentFailed` events. Both `Notification Service` and `Reconciliation Service` subscribe independently and process events at their own pace.
   - **Point-to-Point Messaging (`reconciliation.results` queue):** `Reconciliation Service` sends discrepancy/settlement resolution messages back to `PayLink Core`'s `Event consumer` inbound adapter so `Unknown` payments can transition to `Completed` or `Failed`.

## Options Considered

| Option | Advantages | Trade-offs |
| :--- | :--- | :--- |
| **Sync Core + Broker Pub-Sub/Messaging (Chosen)** | • **Resilience & fault isolation:** An SMS provider outage retries in `Notification Service` without failing payments.<br>• **Extensibility:** Adding new consumers (e.g., analytics or a new notification channel) requires zero changes to `Payment Processing`.<br>• **Guaranteed delivery:** Transactional Outbox prevents lost events if the broker restarts. | • Eventual consistency between payment completion and notification/reconciliation state.<br>• Requires idempotent consumers (deduplicating redelivered broker messages) and broker infrastructure in Docker Compose. |
| **All-Synchronous (Direct calls everywhere)** | • Simple control flow and immediate consistency.<br>• No message broker container needed. | • Slow or failing SMS gateways slow down or break bill payments.<br>• Tight coupling between `Payment Processing`, `Notifications`, and `Reconciliation`. |
| **All-Asynchronous (Event choreography for every step)** | • Maximum decoupling between every module. | • Simple operations like `InquireBill` or immediate insufficient-funds rejection become overly complex.<br>• Harder to enforce strict idempotency and immediate API responses. |

## Consequences
- **Positive:** Directly satisfies Hard Case #5 (SMS outage does not fail payment) and cleanly supports evolving `Notifications` and `Reconciliation` into independent broker-connected services in `docker-compose.yml`.
- **Negative:** Both `Notification Service` and `Reconciliation Service` must track processed `eventId`s to guarantee at-least-once broker delivery never causes duplicate SMS messages or double reconciliation entries.