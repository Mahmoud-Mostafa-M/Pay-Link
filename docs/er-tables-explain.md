### Accounts and Wallet

users: Everyone who can log in: customers, agents, admins, support staff, and one special SYSTEM user that owns PayLink's own wallet for fee income. The role column says who they are, verification_level (BASIC or VERIFIED) sets their daily limit, and blocked_until stores a velocity or support block.

**wallets**: One wallet per user, in EGP. It has no balance column on purpose. The balance is always calculated from the ledger, so nobody can overwrite it by mistake.

**ledger_entries**: The most important table. Every money movement adds a row: top-up, hold, release, final charge, fee income, commission or refund. Rows are never edited or deleted. Sara's available balance is the sum of her AVAILABLE entries, and her held balance is the sum of her HELD entries.

**holds**: The reservation of money for one payment. When Sara pays 352.50 EGP, a hold is created as ACTIVE. It becomes CAPTURED if the biller confirms, or RELEASED if the payment fails. It makes it easy to check that a hold is released only once.

**topups**: A record of each deposit into a wallet, by simulated card or by agent cash. If an agent took the cash, agent_id says which one.

### Biller Catalog

**billers**: The companies you pay (ElectroCo, AquaCo, TopUpNet, NetCo). It stores the biller's code, service type, protocol, min and max amounts, and an active flag so an admin can disable one without code changes.

**biller_input_fields**: What the customer must enter for each biller. ElectroCo needs a meter number, TopUpNet a phone number. The app reads this table to build the form (FR-7), and a regex validates the input.

### Payment Processing

**payments**: One row per payment attempt, and the center of the system. It holds the unique reference, customer, optional agent, biller, bill number, bill amount, fee, total (350.00 + 2.50 = 352.50) and the current state from the life cycle. The version column prevents two processes from updating the same payment at once.

**payment_state_history**: Every state change of a payment (Initiated → FundsHeld → SentToBiller → Completed, and so on), with the reason and time. Support uses it to see the full history of a payment (FR-20).

**idempotency_keys**: Stops double charges. The app sends a unique key per user (`user_id`, `key`) with each payment request. If the same key arrives again from that user, PayLink finds the stored result here and returns it instead of creating a second payment (hard case 1).

**outbox_events**: Stores outgoing payment events (`PaymentCompleted`, `PaymentFailed`) in the exact same database transaction as the payment update. A background relay reads unpublished rows (`published_at` is null) and pushes them to the message broker so no event is ever lost if the broker restarts.

### Biller Integration

**biller_requests**: A log of every message exchanged with a biller: requests sent, responses received and async callbacks. It also tracks retry attempts and next_retry_at for Unknown payments (1, 5 and 15 minutes). A second "success" callback from TopUpNet is logged here and ignored (hard case 6).

### Fees and Commissions

**fee_rules**: How a biller's fee is calculated: FIXED (2.50 EGP), PERCENT (1.5%, minimum 1 EGP) or TIERED (internet).

**fee_tiers**: The steps for tiered fees. For internet, one row says 2 EGP up to 200 and another says 4 EGP above that. Only TIERED rules use it.

**promotions**: A period (start and end date) in which a chosen biller's fee is 0. The fee calculator checks this table first.

**app_settings**: Key-value configuration: daily limits, min and max payment, the 40% commission, the velocity rule, timeouts and retry counts. The brief says to keep these in configuration, and this lets an admin change them without redeploying (FR-24).

### Notifications

**notification_templates**: The message texts for each channel (SMS, EMAIL, PUSH) and event, such as "payment successful" or "payment failed: {reason}".

**notifications**: Each message sent to a user. It tracks the event ID and channel (to prevent duplicate sends), recipient contact info from the event, status (PENDING, SENT, UNDELIVERED), number of attempts, next retry time, and last error. If the SMS provider is down, the payment still completes, and the message is retried 3 times and then marked UNDELIVERED (hard case 5).

Fraud Checks

**fraud_events**: A log of the fraud rule results (blocked account, daily limit, velocity). It shows why a payment was rejected and helps support investigate.

### Reconciliation

**payment_snapshots**: Reconciliation's own local copy of payment facts (reference, biller, amount, state, and payment `version`), updated from broker events. It ignores duplicate or out-of-order events whose version is not newer, allowing Reconciliation to compare against biller files without querying the core `payments` table directly.

**settlement_files**: One row per daily file received from a biller (biller, date, filename, processing status).

**settlement_records**: The lines inside a settlement file: the biller's reference, amount and status for each payment it received.

**reconciliation_differences**: The mismatches found when settlement records are compared with `payment_snapshots`. Examples are a payment the biller has but PayLink marked Failed (hard case 7), or a missing payment. Each has a review_status so support can resolve it.

### Cross-cutting and optional

**audit_logs**: Records who did what, when and why for every money movement and admin action (FR-25). It stores the old and new values, such as an admin changing a fee. The quality target is that 100% of money movements have an audit record.

refund_requests (optional, FR-27): For a customer asking for a refund of a completed payment. It records who requested it, who approved it (support) and the status. It is separate from the automatic refund of failed payments, which only uses the ledger and holds.

## How they work together

For Sara's payment, the flow touches the tables in this order:

1. `billers` and `biller_input_fields` build the form.
2. `payments` is created, and `fee_rules` (and promotions) calculate the fee.
3. `fraud_events` and `app_settings` support the checks.
4. `holds` and `ledger_entries` reserve the money.
5. `idempotency_keys` protect against repeats.
6. `biller_requests` log the call to ElectroCo.
7. `payment_state_history`, `audit_logs`, and `outbox_events` record every change and queue the event for the message broker.
8. `notifications` send the SMS and push message, while `payment_snapshots` saves Reconciliation's copy of the payment.
9. At night, `settlement_files` and `settlement_records` are compared against `payment_snapshots`, and any differences go into `reconciliation_differences`.