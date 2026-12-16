# ADR-001: Core Architecture Style — Hexagonal Modular Monolith

## Context
PayLink must handle strict financial invariants (immutable ledger entries, held balances, idempotent payments) while integrating with multiple external billers using different protocols (REST JSON, SOAP XML, async callbacks) and absorbing breaking biller API changes (such as ElectroCo v2's field renames, piaster conversion, and request signing) without modifying core business logic.

## Decision
We adopt a **Hexagonal Modular Monolith** (Ports & Adapters) for `PayLink Core`, wrapped in a **Client-Server** boundary for external apps/terminals, and evolved with **Event-Driven / Pub-Sub** workers for `Notifications` and `Reconciliation`.

Inside `PayLink Core`:
- **Driving (Inbound) Adapters** (`REST controllers`, `Biller callback controller`, `Scheduler`, `Event consumer`) translate external triggers into calls on **Inbound Ports** (use-case interfaces).
- **Domain Modules** (`Accounts & Wallet`, `Biller Catalog`, `Payment Processing`, `Fees & Commissions`, `Fraud Checks`) contain pure business rules and depend only on **Outbound Port** interfaces (`BillerGateway`, `Repository`, `EventPublisher`, `AuditLog`).
- **Driven (Outbound) Adapters** (`ElectroCoAdapter`, `AquaCoAdapter`, `TopUpNetAdapter`, `PostgreSQLAdapter`, `OutboxPublisher`) sit outside the core and implement those ports.

## Options Considered

| Option | Advantages | Trade-offs |
| :--- | :--- | :--- |
| **Hexagonal Modular Monolith (Chosen)** | • **High modifiability:** Swapping or upgrading a biller (e.g., ElectroCo v2) changes only one outbound adapter.<br>• **High testability:** Domain rules and state transitions can be unit-tested in isolation with mock ports.<br>• **ACID transactions:** Balance holds, ledger entries, and audit logs commit atomically in one transaction. | • More boilerplate interfaces/mappers between ports and adapters than a plain layered app.<br>• Requires team discipline (code reviews) so modules do not bypass public interfaces. |
| **Microservices (8 separate services)** | • Independent deployment and scaling per module.<br>• Hard physical isolation between teams. | • Distributed transactions (2PC/Sagas) required just to hold wallet funds and record a payment.<br>• High operational, network, and debugging overhead. |
| **Plain Layered (N-Tier) Monolith** | • Fast initial setup with fewer interfaces.<br>• Familiar controller -> service -> repository flow. | • Biller protocol details and ORM entities easily leak into core payment logic, making ElectroCo v2 changes riskier. |

## Consequences
- **Positive:** The ElectroCo v2 change request is isolated strictly to `ElectroCoAdapter`. Domain unit tests easily exceed the 70% coverage target without needing live databases or billers.
- **Negative:** Developers must maintain clean port interfaces and DTO mappings at module boundaries.