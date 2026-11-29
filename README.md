# PayGuard AI – Idempotent Payment & Financial Ledger Engine

An enterprise-grade financial backend service built with **Java 21**, **Spring Boot 3**, and **PostgreSQL**. Engineered to eliminate duplicate payment processing across distributed networks and maintain an immutable, mathematically balanced double-entry accounting ledger.

---

## 1. High-Level Architecture

```
                      Client / Payment Gateway
                                 │
                                 ▼
                     [ POST /api/v1/payments ]
                     (Header: Idempotency-Key)
                                 │
                                 ▼
                    ┌─────────────────────────┐
                    │   Idempotency Service   │
                    └────────────┬────────────┘
                                 │
            ┌────────────────────┴────────────────────┐
            ▼                                         ▼
   [Key Already Seen?]                       [New Key Detected]
            │                                         │
    ┌───────┴────────┐                                ▼
    │ Check Status   │                     Acquire IN_PROGRESS Lock
    └───────┬────────┘                                │
    COMPLETED?  IN_PROGRESS?                          ▼
        │            │                    Execute Payment Processing
        │       409 Conflict                          │
        ▼                                             ▼
  Return Cached                               Post Double-Entry
  JSON Response                             Ledger Transaction
(idempotentReplay)                                    │
                                                      ▼
                                            Mark Key as COMPLETED
                                                      │
                                                      ▼
                                            201 Created Response
```

---

## 2. Core Engineering Capabilities

### A. Idempotent Transaction Guarantee
- **Atomic Locking & State Transition**: Uses unique database constraints and state tracking (`IN_PROGRESS`, `COMPLETED`, `FAILED`) to protect against concurrent duplicate execution.
- **Payload Tampering Detection**: Calculates a SHA-256 hash of the incoming request payload. If a client attempts to reuse an existing idempotency key with modified financial attributes (e.g. changing the transaction amount), the request is rejected with `422 Unprocessable Entity`.
- **Zero-Latency Replay**: When a valid duplicate request arrives after completion, the original response is replayed directly from the cache with `idempotentReplay: true`, preventing redundant downstream payment charges.

### B. Double-Entry Accounting Invariant
- **Fundamental Rule**: Every financial event creates at least two balancing entries such that:
  $$\sum \text{Debits} = \sum \text{Credits}$$
- **ACID Boundaries**: All ledger postings run within atomic database transactions with pessimistic row-level locking (`PESSIMISTIC_WRITE`) on account balances to prevent lost updates under high concurrency.
- **Auditable Chart of Accounts**:
  - `CUSTOMER_RECEIVABLE` (Asset)
  - `DELTA_TICKET_REVENUE` (Revenue)
  - `STRIPE_FEES` (Expense)
  - `REFUND_PAYABLE` (Liability)

---

## 3. Tech Stack

- **Runtime**: Java 21 / 25
- **Framework**: Spring Boot 3.4
- **Persistence**: Spring Data JPA, Hibernate, PostgreSQL / H2
- **Build System**: Gradle 9.0
- **Testing**: JUnit 5, Spring Boot Test

---

## 4. Getting Started

### Prerequisites
- JDK 21 or higher
- (Optional) Docker for PostgreSQL & Redis

### Quick Start (Local Run)
The application comes preconfigured with an in-memory transactional database for zero-friction local execution:

```bash
# Clone the repository
git clone https://github.com/<your-username>/payguard-ai.git
cd payguard-ai

# Build and run the service
./gradlew bootRun
```

The service will start on port `8080`.

---

## 5. API Demonstration & cURL Suite

### Step 1: Submit an Initial Payment (Creates Transaction)
```bash
curl -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: delta-tx-9942" \
  -d '{
    "bookingReference": "DL-NYC-SFO",
    "customerId": "CUST-8812",
    "amount": 450.00,
    "currency": "USD",
    "paymentMethodToken": "tok_visa_valid"
  }'
```

**Response (HTTP 201 Created):**
```json
{
  "paymentId": "pi_delta_7b99c011e49b",
  "bookingReference": "DL-NYC-SFO",
  "amount": 450.00,
  "currency": "USD",
  "status": "SUCCEEDED",
  "transactionId": "9d81d2a4-f187-4d94-a2c6-ecdf79386d99",
  "processedAt": "2026-11-29T19:08:31.724",
  "idempotentReplay": false
}
```

---

### Step 2: Retry with the Same Idempotency Key (Instant Replay)
```bash
curl -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: delta-tx-9942" \
  -d '{
    "bookingReference": "DL-NYC-SFO",
    "customerId": "CUST-8812",
    "amount": 450.00,
    "currency": "USD",
    "paymentMethodToken": "tok_visa_valid"
  }'
```

**Response (HTTP 200 OK):**
```json
{
  "paymentId": "pi_delta_7b99c011e49b",
  "bookingReference": "DL-NYC-SFO",
  "amount": 450.00,
  "currency": "USD",
  "status": "SUCCEEDED",
  "transactionId": "9d81d2a4-f187-4d94-a2c6-ecdf79386d99",
  "processedAt": "2026-11-29T19:08:31.724",
  "idempotentReplay": true
}
```
*Notice that `idempotentReplay` is `true` and the transaction was not charged again.*

---

### Step 3: Inspect the Balanced Ledger Audit Trail
```bash
curl -X GET http://localhost:8080/api/v1/ledger/transactions/DL-NYC-SFO
```

**Response (HTTP 200 OK):**
```json
[
  {
    "transactionId": "9d81d2a4-f187-4d94-a2c6-ecdf79386d99",
    "referenceId": "DL-NYC-SFO",
    "description": "Flight ticket payment for booking DL-NYC-SFO (Stripe: pi_delta_7b99c011e49b)",
    "createdAt": "2026-11-29T19:08:31.720",
    "entries": [
      {
        "accountNumber": "CUSTOMER_RECEIVABLE",
        "accountName": "Customer Receivables (Stripe/Card)",
        "entryType": "DEBIT",
        "amount": 450.0000
      },
      {
        "accountNumber": "DELTA_TICKET_REVENUE",
        "accountName": "Flight Ticket Revenue",
        "entryType": "CREDIT",
        "amount": 450.0000
      }
    ]
  }
]
```

---

## 6. Resume Bullet Points (Tailored for Enterprise / Payments Roles)

- **Engineered an Idempotent Payment & Financial Ledger Service** in Java 21 and Spring Boot 3, mitigating network retry double-charges through atomic state tracking and SHA-256 payload tampering validation.
- **Implemented an immutable Double-Entry Accounting Engine** enforcing mathematical debit/credit balance invariants ($\sum \text{Debits} = \sum \text{Credits}$) under ACID boundaries with pessimistic locking for concurrent updates.
- **Designed a clean RESTful architecture** with custom domain exception handlers and integration test suites validating sub-second idempotency replays and ledger audits.
