# PayGuard AI — Distributed Idempotent Payment & Financial Ledger Engine
# PayGuard  Distributed Idempotent Payment & Financial Ledger Engine

An enterprise-grade payment and financial settlement microservice built with **Java 21**, **Spring Boot 3.4**, **Stripe Java SDK**, and **PostgreSQL**. Engineered to eliminate duplicate payment processing across distributed networks, verify asynchronous payment webhooks, and maintain an immutable, mathematically balanced double-entry accounting ledger.

---

## 1. System Architecture

![PayGuard System Architecture](assets/payguard-architecture-dark.png)

---

## 2. Problem Statement & Engineering Challenges

In distributed e-commerce and fintech platforms, network timeouts and retries present three core risks:
1. **The Double-Charge Problem**: A client submits a checkout request, the network connection drops before receiving an acknowledgment, and the client retries. Without atomic idempotency controls, the customer is charged multiple times.
2. **Webhook Spoofing & Duplicate Deliveries**: Payment gateways deliver asynchronous settlement and refund events that can be replayed or forged if raw payloads are not cryptographically verified and deduplicated.
3. **Ledger Discrepancies**: Financial records must satisfy strict double-entry invariants where every debit has an equal credit. Lost updates or non-atomic writes corrupt account balances.

**PayGuard AI** solves these challenges using an atomic idempotency state machine, HMAC-SHA256 webhook signature verification, and a pessimistic-locked double-entry accounting ledger inside ACID database transactions.

In distributed e-commerce and fintech platforms, network timeouts and retries present two major risks:
1. **The Double-Charge Problem**: A client submits a checkout request, the network connection drops or times out before receiving the acknowledgment, and the client automatically retries. Without proper concurrency controls, the user is charged twice.
2. **Ledger Discrepancies**: Financial records must adhere to strict accounting standards where every debit has a matching credit. Lost updates, non-atomic database writes, or unhandled failures leave account balances corrupted.
---

## 3. Core Architectural Capabilities

### A. Idempotency Key State Machine & Tamper Protection (Implemented)
- **Atomic Lock Lifecycle**: Accepts an `Idempotency-Key` HTTP header and manages key states (`IN_PROGRESS`, `COMPLETED`, `FAILED`) in persistent storage. Concurrent in-flight duplicates return `409 Conflict`, and failed attempts automatically release locks for safe retry.
- **Payload Tampering Detection**: Computes a SHA-256 hash of each request body. Reusing an existing key with modified fields (such as an altered amount) is rejected with `422 Unprocessable Entity`.
- **Zero-Latency Replay**: Completed transactions cache their response so network retries return the saved receipt (`idempotentReplay: true`) without re-charging the payment gateway.

### B. Double-Entry Accounting Ledger (Implemented)
- **Strict Invariant**: Enforces the zero-sum accounting equation on every transaction:
  $$\sum \text{Debits} = \sum \text{Credits}$$
- **ACID Boundaries & Pessimistic Locking**: Ledger accounts are locked via `PESSIMISTIC_WRITE` during updates inside `@Transactional` boundaries to prevent lost updates under concurrent load.
- **Chart of Accounts**:
  - `CUSTOMER_RECEIVABLE` (Asset Account)
  - `MERCHANT_REVENUE` (Revenue Account)
  - `STRIPE_FEES` (Expense Account)
  - `REFUND_PAYABLE` (Liability Account)

### C. Stripe Test Mode & HMAC-SHA256 Webhooks (Implemented)
- **Gateway Abstraction (`StripePaymentGateway`)**: Integrates `com.stripe:stripe-java` (`PaymentIntent.create`) forwarding `Idempotency-Key` when `STRIPE_API_KEY` is provided, with a built-in deterministic test simulator (`pi_sim_...`) for zero-dependency offline execution.
- **Webhook Verification (`POST /api/v1/webhooks/stripe`)**: Validates raw incoming webhook payloads against the `Stripe-Signature` header using HMAC-SHA256 (`Webhook.constructEvent`), deduplicates events by `event.id`, settles `payment_intent.succeeded`, and posts balanced ledger reversals on `charge.refunded`.

### D. Phase 2 Roadmap (In Progress)
- **Redis Distributed Lock & Cache**: Fast-path `SETNX` locking and 24-hour TTL replay caching using the `redis:7-alpine` service in `docker-compose.yml`.
- **AI Dispute & Policy Resolver (Spring AI + `pgvector`)**: Semantic indexing of merchant refund policies into PostgreSQL `pgvector` embeddings and structured LLM refund verdicts (`APPROVED`, `REJECTED`, `MANUAL_REVIEW`).
- **AWS Serverless Integration**: S3 policy ingestion triggers and scheduled Lambda jobs for daily ledger reconciliation and stale lock cleanup.

---

## 4. Tech Stack

- **Language & Runtime**: Java 21
- **Framework**: Spring Boot 3.4 (Web, Data JPA, Validation, Actuator)
- **Payment Gateway**: Stripe Java SDK (`stripe-java:28.2.0`)
- **Persistence**: PostgreSQL 16 (`pgvector`), Redis 7 (via Docker Compose), H2 (zero-setup local dev & test profile)
- **Build System**: Gradle 9.0
- **Testing**: JUnit 5, Mockito, Spring MockMvc, multi-threaded concurrency suite

---

## 5. Quickstart & Local Setup

### Run with In-Memory Database (Zero Setup)
```bash
git clone https://github.com/SKKhatai/payguard-ai.git
cd payguard-ai

# Run full test suite (9 tests across 4 suites)
./gradlew test

# Start application locally on port 8080
./gradlew bootRun
```

### Run with Stripe Test Mode & PostgreSQL (Docker Compose)
```bash
docker compose up -d

# Optional: configure Stripe Test Mode keys
export STRIPE_API_KEY=sk_test_your_key
export STRIPE_WEBHOOK_SECRET=whsec_your_secret

./gradlew bootRun --args='--spring.profiles.active=postgres'
```

---

## 6. API Walkthrough & Verification

### 1. Process an Initial Payment (Creates Transaction)
```bash
curl -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: pay-req-9901" \
  -d '{
    "orderReference": "ORD-77412",
    "customerId": "CUST-1044",
    "amount": 250.00,
    "currency": "USD",
    "paymentMethodToken": "pm_card_visa"
  }'
```

**Response (`201 Created`):**
```json
{
  "paymentId": "pi_sim_8a7d11f99c",
  "orderReference": "ORD-77412",
  "amount": 250.00,
  "currency": "USD",
  "status": "SUCCEEDED",
  "transactionId": "5f64d0bb-698e-49b2-a083-d98c6913e712",
  "processedAt": "2026-12-12T16:18:52.120",
  "idempotentReplay": false
}
```

### 2. Retry with the Same Idempotency Key (Instant Replay)
Repeating the exact same request returns **`200 OK`** with `"idempotentReplay": true` and the identical `paymentId` and `transactionId`—guaranteeing the customer is never double-charged.

### 3. Audit Double-Entry Ledger Entries
```bash
curl -X GET http://localhost:8080/api/v1/ledger/transactions/ORD-77412
```

**Response (`200 OK`):**
```json
[
  {
    "transactionId": "5f64d0bb-698e-49b2-a083-d98c6913e712",
    "referenceId": "ORD-77412",
    "description": "Payment for order ORD-77412 (Gateway: pi_sim_8a7d11f99c)",
    "createdAt": "2026-12-12T16:18:52.118",
    "entries": [
      {
        "accountNumber": "CUSTOMER_RECEIVABLE",
        "accountName": "Customer Receivables (Gateway/Cards)",
        "entryType": "DEBIT",
        "amount": 250.0000
      },
      {
        "accountNumber": "MERCHANT_REVENUE",
        "accountName": "Merchant Sales Revenue",
        "entryType": "CREDIT",
        "amount": 250.0000
      }
    ]
  }
]
```

### 4. Stripe Webhook Endpoint
- **Endpoint**: `POST /api/v1/webhooks/stripe`
- **Header**: `Stripe-Signature` (verified via HMAC-SHA256 against raw payload)
- **Handled Events**: `payment_intent.succeeded`, `charge.refunded` (posts balanced ledger reversal entries and deduplicates replayed events)

---

## 7. Automated Test Coverage

Run `./gradlew test` to execute all **9 tests across 4 suites**:
- **`ConcurrencyIdempotencyTest`**: Fires 10 concurrent threads with the same `Idempotency-Key` and verifies only 1 charge and 1 ledger transaction are created.
- **`PaymentAndWebhookControllerTest`**: MockMvc integration tests covering `201`/`200` replays, `400` missing headers, `422` payload tampering, HMAC-SHA256 webhook verification, event deduplication, and refund reversals.
- **`DoubleEntryLedgerServiceTest`**: Mockito unit tests enforcing `ImbalancedLedgerException`, minimum entry validation, `AccountNotFoundException`, and balanced debit/credit updates.
- **`PayguardApplicationTests`**: End-to-end idempotent execution, replay verification, and payload tamper rejection.
