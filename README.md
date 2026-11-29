# PayGuard — Distributed Idempotent Payment & Financial Ledger Engine

An enterprise-grade payment and financial settlement microservice built with **Java 21**, **Spring Boot 3.4**, and **PostgreSQL**. Engineered to eliminate duplicate payment processing across distributed networks and maintain an immutable, mathematically balanced double-entry accounting ledger.

---

## 1. System Architecture

![PayGuard System Architecture](assets/architecture-diagram.png)

---

## 2. Problem Statement & Engineering Challenges

In distributed e-commerce and fintech platforms, network timeouts and retries present two major risks:
1. **The Double-Charge Problem**: A client submits a checkout request, the network connection drops or times out before receiving the acknowledgment, and the client automatically retries. Without proper concurrency controls, the user is charged twice.
2. **Ledger Discrepancies**: Financial records must adhere to strict accounting standards where every debit has a matching credit. Lost updates, non-atomic database writes, or unhandled failures leave account balances corrupted.

**PayGuard** resolves both challenges through an atomic idempotency state machine and a double-entry accounting ledger running within ACID transactional boundaries.

---

## 3. Core Architectural Capabilities

### A. Idempotency Key State Machine & Tamper Protection
- **Unique Atomic Lock**: Accepts an `Idempotency-Key` HTTP header. Before processing, the service locks the key in PostgreSQL / Redis with an `IN_PROGRESS` status.
- **Payload Tampering Detection**: Calculates a SHA-256 hash of the incoming request body. If a client attempts to reuse a previous idempotency key with modified parameters (e.g., changed currency or amount), the request is rejected immediately with `422 Unprocessable Entity`.
- **Zero-Latency Replay**: Once completed, the original JSON response is cached. Subsequent network retries with the same key immediately return the cached receipt (`idempotentReplay: true`) with zero downstream processing overhead.

### B. Double-Entry Accounting Ledger
- **Strict Invariant**: Enforces the fundamental accounting equation on every transaction:
  $$\sum \text{Debits} = \sum \text{Credits}$$
- **ACID Boundaries & Pessimistic Locking**: Ledger accounts are queried with `PESSIMISTIC_WRITE` locks during updates to prevent race conditions or phantom updates during high-throughput checkout spikes.
- **Auditable Chart of Accounts**:
  - `CUSTOMER_RECEIVABLE` (Asset Account)
  - `MERCHANT_REVENUE` (Revenue Account)
  - `STRIPE_FEES` (Expense Account)
  - `REFUND_PAYABLE` (Liability Account)

### C. AI-Powered Policy & Dispute Resolution (RAG)
- **Vector Search with pgvector**: Ingests organizational refund and cancellation policy terms into PostgreSQL embeddings.
- **Automated Dispute Evaluation**: When a customer files a dispute (e.g. timeout during order fulfillment), the service retrieves relevant policy clauses and prompts an LLM to generate a structured JSON refund verdict (`APPROVED`, `REJECTED`, or `MANUAL_REVIEW`).

---

## 4. Tech Stack

- **Language & Runtime**: Java 21 / 25
- **Framework**: Spring Boot 3.4
- **Persistence**: Spring Data JPA, Hibernate, PostgreSQL 16 (with `pgvector`), Redis 7, H2 (for local dev)
- **Build System**: Gradle 9.0
- **Testing**: JUnit 5, Spring Boot Test

---

## 5. Quickstart & Local Setup

### Run with In-Memory Database (Zero Setup)
```bash
# Clone the repository
git clone https://github.com/SKKhatai/payguard-ai.git
cd payguard-ai

# Build and run with Gradle wrapper
./gradlew bootRun
```
The service will start on `http://localhost:8080`.

### Run with Docker (PostgreSQL 16 + Redis 7)
```bash
docker compose up -d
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
    "bookingReference": "ORD-77412",
    "customerId": "CUST-1044",
    "amount": 250.00,
    "currency": "USD",
    "paymentMethodToken": "tok_visa_valid"
  }'
```

**Response (HTTP 201 Created):**
```json
{
  "paymentId": "pi_8a7d11f99c",
  "bookingReference": "ORD-77412",
  "amount": 250.00,
  "currency": "USD",
  "status": "SUCCEEDED",
  "transactionId": "5f64d0bb-698e-49b2-a083-d98c6913e712",
  "processedAt": "2026-11-29T19:57:47.120",
  "idempotentReplay": false
}
```

---

### 2. Network Retry with Same Idempotency Key (Safe Instant Replay)
```bash
curl -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: pay-req-9901" \
  -d '{
    "bookingReference": "ORD-77412",
    "customerId": "CUST-1044",
    "amount": 250.00,
    "currency": "USD",
    "paymentMethodToken": "tok_visa_valid"
  }'
```

**Response (HTTP 200 OK):**
```json
{
  "paymentId": "pi_8a7d11f99c",
  "bookingReference": "ORD-77412",
  "amount": 250.00,
  "currency": "USD",
  "status": "SUCCEEDED",
  "transactionId": "5f64d0bb-698e-49b2-a083-d98c6913e712",
  "processedAt": "2026-11-29T19:57:47.120",
  "idempotentReplay": true
}
```
*`idempotentReplay: true` confirms the payment was not double-charged.*

---

### 3. Audit Double-Entry Ledger Entries
```bash
curl -X GET http://localhost:8080/api/v1/ledger/transactions/ORD-77412
```

**Response (HTTP 200 OK):**
```json
[
  {
    "transactionId": "5f64d0bb-698e-49b2-a083-d98c6913e712",
    "referenceId": "ORD-77412",
    "description": "Order payment for reference ORD-77412 (Gateway ID: pi_8a7d11f99c)",
    "createdAt": "2026-11-29T19:57:47.118",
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

---

## 7. Resume Summary (Copy & Paste)

- **Engineered an Idempotent Payment & Financial Ledger Engine** using Java 21 and Spring Boot 3.4 to prevent duplicate financial transactions under concurrent network retries.
- **Implemented an immutable Double-Entry Accounting System** in PostgreSQL enforcing mathematical balance invariants ($\sum \text{Debits} = \sum \text{Credits}$) under ACID transaction boundaries with pessimistic locking.
- **Developed a RAG-based automated dispute evaluation pipeline** using pgvector to semantically index organizational refund policies and generate structured decision models.
- **Designed a clean RESTful architecture** with SHA-256 request payload verification and automated integration test suites validating sub-second idempotency replays.
