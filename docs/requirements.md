## Problem Summary

PayLink is a digital wallet and bill payment platform that allows customers to pay bills through its mobile app or at retail agents equipped with PayLink terminals. The company generates revenue by charging a small service fee per transaction.

## User Stories

### FR-1: Customer Registration with Basic Verification (Priority: Must)
**User Story:** As a new customer, I want to register an account with a default basic verification level so that I can start using PayLink within basic daily limits.
**Acceptance Criteria:**
- **Given** a visitor submits valid registration details, **When** the registration request is processed, **Then** a customer account and wallet are created with a `Basic` verification level, `0.00 EGP` available and held balances, and a `5,000.00 EGP` daily payment limit.
- **Given** a registration request uses an already registered identifier or invalid input, **When** the request is validated, **Then** the system rejects registration with a descriptive validation error and creates no account or wallet.

---

### FR-2: Account Verification Upgrade (Priority: Should)
**User Story:** As a basic customer, I want my account upgraded to verified status so that I can pay higher daily bill amounts.
**Acceptance Criteria:**
- **Given** an active customer account currently has a `Basic` verification level, **When** their verification upgrade is approved, **Then** the account verification level updates to `Verified` and the daily payment limit increases from `5,000.00 EGP` to `30,000.00 EGP`.

---

### FR-3: View Wallet Balances and Transaction History (Priority: Must)
**User Story:** As a customer, I want to view my available balance, held balance, and transaction history so that I know how much money I can spend and what payments are in progress.
**Acceptance Criteria:**
- **Given** an authenticated customer has completed and in-flight transactions, **When** they query their wallet overview, **Then** the system returns exact decimal values for `availableBalance` and `heldBalance` along with a chronological history of wallet movements and payments.

---

### FR-4: Wallet Top-Up (Priority: Must)
**User Story:** As a customer, I want to top up my wallet via a simulated card or agent cash deposit so that I have sufficient funds to pay utility bills.
**Acceptance Criteria:**
- **Given** an active customer wallet and a positive exact-decimal top-up amount, **When** a simulated card or agent cash top-up succeeds, **Then** a credit ledger entry is recorded and the wallet's `availableBalance` increases by the exact top-up amount.
- **Given** a simulated card top-up is declined or the amount is invalid (`<= 0`), **When** the top-up is processed, **Then** no ledger entry is created and the wallet balance remains unchanged.

---

### FR-5: Immutable Ledger & Derived Balances (Priority: Must)
**User Story:** As a financial auditor, I want every balance change recorded as an immutable ledger entry from which balances are computed so that wallet balances are never overwritten directly.
**Acceptance Criteria:**
- **Given** any top-up, fund hold, hold release, final payment charge, or refund occurs, **When** the operation is persisted, **Then** an immutable exact-decimal ledger entry is appended and the wallet's `availableBalance` and `heldBalance` equal the sum of their respective ledger entries.

---

### FR-6: Biller and Service Administration (Priority: Must)
**User Story:** As an admin, I want to add, edit, and disable billers and their services so that I can manage available utility providers safely.
**Acceptance Criteria:**
- **Given** an authenticated admin submits valid biller or service configuration changes, **When** the changes are saved, **Then** the biller catalog updates immediately and an audit log entry is recorded.
- **Given** an admin disables an existing biller or service, **When** a customer subsequently attempts a bill inquiry or payment for that biller, **Then** the request is rejected with a clear message stating the service is unavailable.

---

### FR-7: View Active Billers and Required Input Fields (Priority: Must)
**User Story:** As a customer, I want to view the list of active billers and the input fields each requires so that I submit the right account or meter details for each utility.
**Acceptance Criteria:**
- **Given** active and disabled billers exist in the catalog, **When** a customer requests the biller catalog, **Then** the system returns only active billers along with their service types, minimum/maximum payment bounds, and required input fields (such as meter number or phone number).

---

### FR-8: Bill Inquiry with Fee Breakdown (Priority: Must)
**User Story:** As a customer, I want to run a bill inquiry and see the bill amount, service fee, and total cost before paying so that I can confirm the exact charge.
**Acceptance Criteria:**
- **Given** a customer submits a valid meter or phone number for an active biller, **When** the bill inquiry succeeds, **Then** the system displays the bill amount due, the calculated service fee, and the exact total (`billAmount + serviceFee`).
- **Given** the biller reports an invalid meter/phone number or is unreachable, **When** the bill inquiry fails, **Then** the system returns a descriptive error without modifying the customer's wallet.

---

### FR-9: Pay a Bill from Wallet (Priority: Must)
**User Story:** As a customer, I want to pay a utility bill from my wallet balance so that I can settle bills quickly without visiting a physical office.
**Acceptance Criteria:**
- **Given** an active customer passes all fraud/limit checks and has `availableBalance >= (billAmount + serviceFee)`, **When** they submit a payment and the biller confirms success, **Then** the held total is finalized as a spent charge, PayLink's fee income is credited, and the payment reaches `Completed`.
- **Given** a customer's `availableBalance` is less than `billAmount + serviceFee`, **When** they submit a payment, **Then** the payment transitions from `Initiated` to `Rejected` and zero funds are moved to `heldBalance`.

---

### FR-10: Idempotent Payment Requests (Priority: Must)
**User Story:** As a mobile app client, I want repeated payment requests carrying the same idempotency key to return the original result so that slow-network retries never double-charge a customer.
**Acceptance Criteria:**
- **Given** a payment request with idempotency key `K` has already been accepted and processed (or is currently in progress), **When** a duplicate request arrives with the same key `K`, **Then** the system returns the original payment record and status without creating a second payment or deducting additional funds.

---

### FR-11: Strict Payment Life-Cycle State Machine (Priority: Must)
**User Story:** As a backend architect, I want every payment to follow only the permitted state transitions (`Initiated`, `FundsHeld`, `Rejected`, `SentToBiller`, `Completed`, `Failed`, `Unknown`, `Refunded`) so that payment states remain consistent and terminal states cannot be altered.
**Acceptance Criteria:**
- **Given** a payment is in any valid state, **When** an allowed event occurs (e.g., `Initiated` -> `FundsHeld` -> `SentToBiller` -> `Completed`), **Then** the state transitions atomically and timestamps the change.
- **Given** a payment is in a terminal state (`Completed`, `Rejected`, `Refunded`) or receives an out-of-order event (e.g., `Initiated` -> `Completed`), **When** the invalid transition is attempted, **Then** the system rejects the transition and preserves the existing state.

---

### FR-12: Pre-Biller Fund Hold and Failure Release (Priority: Must)
**User Story:** As a wallet owner, I want payment funds moved from my available balance to a held balance before calling the biller and released back if the payment fails so that I cannot double-spend funds in flight and never lose money on failed bills.
**Acceptance Criteria:**
- **Given** a payment passes fraud checks with sufficient funds, **When** the payment transitions to `FundsHeld` prior to calling the biller, **Then** `availableBalance` decreases by the total amount and `heldBalance` increases by the exact same amount.
- **Given** a biller refuses a payment (e.g., AquaCo rejects an overpayment with an error code) and the payment transitions to `Failed`, **When** the hold is released, **Then** `heldBalance` decreases by the held total, `availableBalance` is restored by the exact amount, and the payment transitions to `Refunded`.

---

### FR-13: Timeout Handling and Scheduled Re-Queries for Unknown Payments (Priority: Must)
**User Story:** As a customer, I want a payment that exceeds the 10-second biller timeout to be marked `Unknown` with funds kept on hold and automatically re-queried so that I am neither prematurely refunded nor double-charged.
**Acceptance Criteria:**
- **Given** a live biller does not respond within `10 seconds` of `SentToBiller`, **When** the timeout expires, **Then** the payment transitions to `Unknown`, funds remain in `heldBalance`, and the customer is notified that the payment is still being processed.
- **Given** a payment is in `Unknown` state, **When** the retry scheduler runs at `1 minute`, `5 minutes`, and `15 minutes`, **Then** the system re-queries the biller up to 3 times—moving to `Completed` if confirmed, `Failed` (then `Refunded`) if refused, or leaving it in `Unknown` for nightly reconciliation if still unresolved.

---

### FR-14: Asynchronous TopUpNet Callbacks with Duplicate Protection (Priority: Must)
**User Story:** As a payment processor, I want to accept asynchronous callbacks from TopUpNet and ignore duplicate notifications so that delayed mobile top-ups complete reliably once.
**Acceptance Criteria:**
- **Given** a TopUpNet payment is awaiting confirmation in `SentToBiller` or `Unknown` state, **When** TopUpNet invokes the callback endpoint with `"success"` (or `"failed"`), **Then** the payment transitions to `Completed` (or `Failed` -> `Refunded`) and settles the held funds accordingly.
- **Given** a TopUpNet payment has already processed its callback and reached a terminal state, **When** TopUpNet sends the same `"success"` callback a second time, **Then** the system ignores the duplicate callback, logs the event, and creates no duplicate ledger entries.

---

### FR-15: Multi-Biller Protocol Integration (Priority: Must)
**User Story:** As a system integrator, I want isolated adapters for our three live billers—ElectroCo (electricity, REST/JSON), AquaCo (water, SOAP-style XML over HTTP), and TopUpNet (mobile top-up, asynchronous REST/JSON)—so that protocol differences and external API changes stay isolated from core payment logic.
**Acceptance Criteria:**
- **Given** customers submit bill inquiries or payments for ElectroCo, AquaCo, and TopUpNet, **When** the Biller Integration module dispatches each request, **Then** each adapter translates between PayLink's internal domain model and the biller's specific wire format (REST/JSON, SOAP/XML, or async REST/JSON) without modifying core payment processing modules.
- **Given** ElectroCo updates its API schema, currency units, or request signing in a future version, **When** the ElectroCo adapter is updated, **Then** no changes are required in Payment Processing, Wallet, Fees, or other biller adapters.

---

### FR-16: Service Fee Calculation and Promotion Rules (Priority: Must)
**User Story:** As a customer, I want service fees calculated accurately according to biller rules and active promotion periods so that I am charged the exact published fee.
**Acceptance Criteria:**
- **Given** no active promotion applies to the selected biller, **When** a fee is calculated, **Then** the system applies a fixed `2.50 EGP` fee for ElectroCo (electricity) and AquaCo (water), and `1.5%` of the top-up amount with a minimum of `1.00 EGP` for TopUpNet (mobile top-up), using exact decimal arithmetic.
- **Given** the current timestamp falls within a configured promotion's start and end dates for a chosen biller, **When** a customer runs an inquiry or payment for that biller, **Then** the service fee is calculated as `0.00 EGP`.

---

### FR-18: Single-Payment and Daily Limit Enforcement (Priority: Must)
**User Story:** As a risk controller, I want payments outside single-transaction limits or exceeding a customer's daily limit rejected with a clear reason so that account tier thresholds are strictly enforced.
**Acceptance Criteria:**
- **Given** a payment amount is below `5.00 EGP` or above `10,000.00 EGP`, **When** fraud checks run on an `Initiated` payment, **Then** the payment transitions to `Rejected` with a clear single-limit error reason and zero funds are held.
- **Given** a `Basic` (`5,000.00 EGP/day`) or `Verified` (`30,000.00 EGP/day`) customer's cumulative daily payment total (including `FundsHeld`, `SentToBiller`, `Unknown`, and `Completed` payments within the current `Africa/Cairo` calendar day) plus the new payment exceeds their tier limit, **When** fraud checks run, **Then** the payment transitions to `Rejected` with a clear daily-limit error reason.

---

### FR-19: Velocity Fraud Check and Temporary Account Block (Priority: Should)
**User Story:** As a fraud prevention system, I want to automatically block an account for 10 minutes when more than 5 payments are attempted within 60 seconds so that rapid automated abuse is stopped.
**Acceptance Criteria:**
- **Given** an account has already initiated `5` payment requests within the trailing `60 seconds`, **When** a `6th` payment request is submitted within that 60-second window, **Then** the 6th payment is `Rejected`, the account is automatically blocked for `10 minutes`, and any payment attempted during those 10 minutes is `Rejected` with an account-blocked reason.

---

### FR-20: Search Payment by Reference and Inspect Full History (Priority: Must)
**User Story:** As a support employee, I want to search any payment by its unique reference and view its full transition and ledger history so that I can investigate and resolve customer issues.
**Acceptance Criteria:**
- **Given** a payment exists with a unique payment reference, **When** a support employee searches by that reference, **Then** the system returns the payment summary, current state, chronological state transition history with timestamps, associated ledger entries, and notification delivery statuses.

---

### FR-21: Manual Account Block and Unblock (Priority: Should)
**User Story:** As a support employee, I want to manually block and unblock customer accounts so that I can contain suspicious activity or restore legitimate access.
**Acceptance Criteria:**
- **Given** an authenticated support employee submits a block (or unblock) action with a reason for a customer account, **When** the action is saved, **Then** the account status updates immediately, blocked accounts fail fraud checks on any new payment attempts, and an audit log entry is recorded.

---

### FR-22: SMS and Push Notifications on Payment Outcome (Priority: Must)
**User Story:** As a customer, I want to receive both an SMS and a push notification when my payment completes or fails so that I have immediate confirmation of the outcome and any failure reason.
**Acceptance Criteria:**
- **Given** a payment transitions to `Completed` or `Failed`, **When** the state transition is committed, **Then** the Notifications module dispatches both an SMS and a push message to the customer containing the payment reference, amount, and status (including the refusal reason if `Failed`).

---

### FR-23: Notification Retry and Undelivered Handling (Priority: Should)
**User Story:** As a system operator, I want failed SMS or email notifications retried up to 3 times and then marked `Undelivered` so that external messaging outages never fail completed payments.
**Acceptance Criteria:**
- **Given** the SMS or email gateway fails to deliver a notification for a `Completed` payment, **When** the retry mechanism executes, **Then** the payment remains `Completed` and the notification is retried up to `3 times` before being marked `Undelivered`.

---

### FR-24: Dynamic Fee and Limit Configuration Without Redeployment (Priority: Should)
**User Story:** As an admin, I want to update service fees, promotion schedules, and transaction limits dynamically without redeploying the application so that business rules can adapt at runtime.
**Acceptance Criteria:**
- **Given** fee rules, promotion windows, and transaction limits are persisted in configuration tables rather than hardcoded, **When** an admin updates a fee or limit value, **Then** all subsequent bill inquiries and fraud checks immediately apply the updated values without restarting or redeploying services, and the change is logged in the audit trail.

---

### FR-25: Comprehensive Audit Logging (Priority: Must)
**User Story:** As a compliance officer, I want 100% of money movements and administrative/support actions written to an audit log with actor, timestamp, and reason so that all financial and configuration activity is fully traceable.
**Acceptance Criteria:**
- **Given** any wallet ledger movement occurs or any admin/support user modifies billers, fees, limits, or account block states, **When** the operation completes, **Then** an immutable audit record is persisted capturing who performed the action, when it occurred, the affected entity, and the reason.

---

### FR-26: Daily Settlement Reconciliation Report (Priority: Should)
**User Story:** As an operations analyst, I want the system to generate a daily reconciliation report comparing PayLink's payment records against a biller's nightly settlement file so that discrepancies are flagged for support review.
**Acceptance Criteria:**
- **Given** a biller's nightly settlement file is processed against PayLink's payment records for that day, **When** the reconciliation job runs, **Then** it produces a daily reconciliation report matching confirmed payments, resolving any `Unknown` payments confirmed in the file, and flagging discrepancies (such as a payment listed as paid in the settlement file but marked `Failed` in PayLink) for support review.

---

### Requirement Conflicts Resolved

#### Conflict 1: Immutable `Completed` State (`FR-11` — Must) vs. Post-Completion Refunds (`FR-27` — Could)
* **Question Raised:** Section 2.5 defines `Completed` as a final terminal state and permits transitioning to `Refunded` only from `Failed`. However, `FR-27` allows a customer to request a refund of an already `Completed` payment upon support approval. Should `Completed` payments be allowed to transition backward or into `Refunded`?
* **Decision:** Enforce `FR-11` (**Must**) over `FR-27` (**Could**) and exclude `FR-27` from the system scope. `Completed`, `Rejected`, and `Refunded` remain strictly terminal states with no outbound transitions.

#### Conflict 2: Zero-Fee Promotion (`FR-16` — Must) vs. 40% Agent Commission (`FR-17` — Should)
* **Question Raised:** During a configured promotion period, `FR-16` sets the customer service fee to `0.00 EGP` for a chosen biller, whereas `FR-17` awards agents a `40%` commission calculated from the service fee. When a promotion is active, does an agent earn `0.00 EGP` commission or a separate flat payout?
* **Decision:** Prioritize `FR-16` (**Must**) over `FR-17` (**Should**) and exclude `FR-17` (along with `FR-28`, which reports commissions paid). Customer-initiated wallet payments remain the single supported payment channel.

#### Conflict 3: Live Bill Inquiry & 10-Second Timeout (`FR-8`, `FR-13` — Must) vs. NetCo Daily Batch CSV (`FR-15` — Must)
* **Question Raised:** `FR-8` requires a live bill inquiry showing the amount, fee, and total before payment, and `FR-13` marks payments `Unknown` after a 10-second timeout with retries at 1, 5, and 15 minutes. Conversely, Section 2.4 specifies that NetCo has no live inquiry and processes payments via a daily CSV upload with results returned the next morning. How should batch billers interact with live inquiry and timeout rules?
* **Decision:** Because `FR-15` requires supporting at least 3 billers with different formats and explicitly marks NetCo batch as optional, we scoped `FR-15` strictly to the three live billers (**ElectroCo**, **AquaCo**, and **TopUpNet**) and excluded NetCo. All integrated billers support live inquiries and adhere to the 10-second timeout lifecycle.

---

### Specification Ambiguities & Edge Cases Resolved

#### Ambiguity 1: Computing Both `availableBalance` and `heldBalance` from an Immutable Ledger (`FR-5` & `FR-12`)
* **Question Raised:** `FR-5` mandates that wallet balances are never overwritten directly and are always computed as the sum of immutable ledger entries, while `FR-12` requires moving funds from `availableBalance` to `heldBalance` before calling a biller. If a hold only records a single generic entry, how are available and held balances computed separately without mutating balance fields?
* **Decision:** Classify every ledger entry with an explicit entry type (`TOPUP`, `HOLD`, `HOLD_RELEASE`, `CAPTURE`, `FEE`, `REFUND`). `availableBalance` is computed from `TOPUP + HOLD_RELEASE + REFUND - HOLD`, while `heldBalance` is computed from `HOLD - HOLD_RELEASE - CAPTURE`, keeping both balances 100% ledger-derived.

#### Ambiguity 2: Daily Limit Accounting for `Unknown` Payments and Midnight Resets (`FR-13` & `FR-18`)
* **Question Raised:** When a biller times out after 10 seconds (`FR-13`), the payment enters `Unknown` and funds remain held. Does an `Unknown` payment count toward the customer's daily limit (`5,000.00 EGP` Basic / `30,000.00 EGP` Verified) while pending, and what timezone resets the daily window?
* **Decision:** Count all payments in `FundsHeld`, `SentToBiller`, `Unknown`, and `Completed` states toward the customer's daily limit (excluding only `Rejected` and `Refunded` payments) so users cannot bypass tier limits while a biller is slow. Reset daily limit windows at `00:00` local Egypt time (`Africa/Cairo`).

#### Ambiguity 3: Agent Payment Funding Source & Limit Ownership (`FR-17` & `FR-18`)
* **Question Raised:** For agent-assisted payments (`FR-17`), the specification does not state whether funds are debited from the agent's terminal wallet or the customer's wallet, nor whose daily limit applies.
* **Decision:** Resolved alongside Conflict 2 by scoping out `FR-17` (**Should**), eliminating multi-party wallet debit ambiguity while preserving all 19 **Must** requirements and 6 unambiguous **Should** requirements (25 user stories total).

---

### Non-Functional Requirments

### NFR-1: Correctness
0 double charges and 0 negative balances in
the concurrency and duplicate tests.

### NFR-2: Performance
100 payments per second sustained for 1 minute
against the mock billers.

### NFR-3: Resiliance
A biller outage does not stop payments to other
billers.

### NFR-4: Modifiability 
Adding a biller touches only the Biller Integration module and configuration.

### NFR-5: Auditability
100% of money movements have an audit record
with who, when and why.

### NFR-6: Testability
At least 70% line coverage on domain logic,
measured in CI.
