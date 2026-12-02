# Idempotent Transaction Processor

A production-ready, idempotent background transaction processing service built with **Spring Boot 3** (backend) and **React 19 + Vite** (frontend).

---

## Table of Contents
- [Architecture Overview](#architecture-overview)
- [Tech Stack](#tech-stack)
- [Getting Started](#getting-started)
- [Application URLs](#application-urls)
- [API Endpoints](#api-endpoints)
- [Request & Response Payloads](#request--response-payloads)
- [Idempotency Strategy](#idempotency-strategy)
- [Transaction Lifecycle](#transaction-lifecycle)
- [Retry Mechanism](#retry-mechanism)
- [Spring Profiles](#spring-profiles)
- [Database](#database)
- [Use Cases](#use-cases)
- [Running Tests](#running-tests)
- [Design & Flow Diagram](#design--flow-diagram)

---

## Architecture Overview

```
idempotent-tx-processor/
├── backend/                  # Spring Boot application
│   ├── src/main/java/com/idempotent/assessment/
│   │   ├── config/           # SecurityConfig, OpenApiConfig, RetryScheduler
│   │   ├── controller/       # TransactionController (REST layer)
│   │   ├── entity/           # Transaction JPA entity, TransactionStatus enum
│   │   ├── exception/        # GlobalExceptionHandler, custom exceptions
│   │   ├── facade/           # TransactionFacade (business logic)
│   │   ├── mapper/           # TransactionMapper (MapStruct)
│   │   ├── repository/       # TransactionRepository (JPA + custom queries)
│   │   └── dto/              # request/ and response/ DTOs
│   ├── src/main/resources/
│   │   ├── application.yaml  # Multi-profile config (dev/prod)
│   │   └── db/migration/     # Flyway SQL migrations
│   ├── src/test/             # JUnit unit tests
│   └── acceptanceTest/       # Cucumber BDD acceptance tests
├── integration-tests/        # Spring MockMvc integration tests
├── frontend/                 # React + Vite SPA
└── docs/                     # Design document and flow diagram
```

---

## Tech Stack

| Layer       | Technology                              |
|-------------|------------------------------------------|
| Backend     | Java 21, Spring Boot 3, Spring Security  |
| ORM         | Spring Data JPA, Hibernate               |
| Mapping     | MapStruct                                |
| Migrations  | Flyway                                   |
| API Docs    | SpringDoc OpenAPI 3 (Swagger UI)         |
| Dev DB      | H2 (in-memory)                           |
| Prod DB     | PostgreSQL                               |
| Frontend    | React 19, Vite, Axios                    |
| Testing     | JUnit 5, Mockito, Cucumber, MockMvc      |

---

## Getting Started

### Prerequisites
- Java 21+
- Node.js 18+
- Gradle (wrapper included)

### Run Backend (dev profile — H2)
```powershell
cd idempotent-tx-processor
.\gradlew :backend:bootRun
```

### Run Frontend
```powershell
cd frontend
npm install
npm run dev
```

### Run All Tests
```powershell
.\gradlew :backend:test :backend:acceptanceTest :integration-tests:test
```

---

## Application URLs

| Service            | URL                                              |
|--------------------|--------------------------------------------------|
| Backend API        | http://localhost:8082/api/v1/transactions        |
| Swagger UI         | http://localhost:8082/swagger-ui/index.html      |
| OpenAPI JSON       | http://localhost:8082/v3/api-docs                |
| H2 Console (dev)   | http://localhost:8082/h2-console                 |
| Frontend UI        | http://localhost:5173                            |

### H2 Console Connection Details
| Field      | Value                        |
|------------|------------------------------|
| JDBC URL   | `jdbc:h2:mem:assessment`     |
| Username   | `sa`                         |
| Password   | `password`                   |

---

## API Endpoints

| Method | Path                              | Description                        | Response     |
|--------|-----------------------------------|------------------------------------|--------------|
| POST   | `/api/v1/transactions`            | Submit a new transaction           | 201 Created  |
| GET    | `/api/v1/transactions`            | Get all transactions               | 200 OK       |
| GET    | `/api/v1/transactions/{id}`       | Get transaction by business ID     | 200 OK       |
| GET    | `/api/v1/transactions/summary`    | Get count per status               | 200 OK       |

### Error Responses

| HTTP Status | Scenario                                      |
|-------------|-----------------------------------------------|
| 400         | Validation error (missing/invalid fields)     |
| 404         | Transaction not found                         |
| 409         | Duplicate requestId or duplicate transactionId|
| 500         | Unexpected server error                       |

---

## Request & Response Payloads

### POST `/api/v1/transactions` — Submit Transaction

**Request Body:**
```json
{
  "transactionId": "TXN-001",
  "accountId": "ACC-123",
  "transactionType": "CREDIT",
  "amount": 250.00,
  "currency": "USD",
  "sequenceNumber": 1,
  "requestId": "REQ-abc-001"
}
```

**Success Response (201):**
```json
{
  "transactionId": "TXN-001",
  "accountId": "ACC-123",
  "transactionType": "CREDIT",
  "amount": 250.00,
  "currency": "USD",
  "sequenceNumber": 1,
  "requestId": "REQ-abc-001",
  "status": "PROCESSED",
  "retryCount": 0,
  "createdAt": "2026-12-02T00:00:00",
  "updatedAt": "2026-12-02T00:00:01"
}
```

**Duplicate Response (409):**
```json
{
  "error": "Duplicate Transaction",
  "message": "Request with requestId 'REQ-abc-001' was already processed. Status: PROCESSED"
}
```

### GET `/api/v1/transactions/summary`

**Response (200):**
```json
{
  "PROCESSED": 10,
  "FAILED": 2,
  "RETRY_PENDING": 1,
  "DUPLICATE": 3,
  "RECEIVED": 0,
  "PROCESSING": 0
}
```

### Retry Simulation
- Submit with `transactionId: "RETRY_ME"` → status will be `RETRY_PENDING`; the scheduler will retry up to 3 times then mark `FAILED`.
- Submit with `transactionId: "FAIL_ME"` → status will be `FAILED` immediately (non-retryable).

---

## Idempotency Strategy

The system uses **two-level idempotency**:

1. **Request-level (`requestId`)** — The `requestId` is a client-generated unique key per request attempt. If the same `requestId` is received again, the system returns HTTP **409** without reprocessing.

2. **Business-level (`transactionId`)** — The `transactionId` is the unique business identifier. If a different `requestId` arrives for an already-processed `transactionId`, the system returns HTTP **409** (duplicate business transaction).

> **How to test idempotency:**
> - Same `requestId` twice → 409 (idempotent repeat)
> - Same `transactionId`, different `requestId` → 409 (business duplicate)
> - New `requestId` + new `transactionId` → 201 (new transaction)

---

## Transaction Lifecycle

```
RECEIVED → PROCESSING → PROCESSED
                      ↘ RETRY_PENDING → (retry) → PROCESSED
                                               ↘ FAILED (after max retries)
                      ↘ FAILED (non-retryable)
```

| Status        | Description                                              |
|---------------|----------------------------------------------------------|
| RECEIVED      | Transaction accepted and persisted                       |
| PROCESSING    | Business logic executing                                 |
| PROCESSED     | Successfully completed                                   |
| RETRY_PENDING | Transient failure; awaiting retry by scheduler           |
| FAILED        | Permanent failure or max retries exceeded                |
| DUPLICATE     | (Legacy/informational) — now returns 409 exception       |

---

## Retry Mechanism

- A `@Scheduled` job (`RetryScheduler`) runs every **30 seconds** (configurable via `app.retry.fixed-delay-ms`).
- Each `RETRY_PENDING` transaction is retried up to **3 times** (configurable via `app.retry.max-attempts`).
- After exceeding max attempts, the transaction is marked `FAILED`.
- The `retryCount` field on the transaction tracks the number of attempts.

---

## Spring Profiles

| Profile | Database   | DDL        | SQL Logging |
|---------|------------|------------|-------------|
| `dev`   | H2 in-mem  | validate   | enabled     |
| `prod`  | PostgreSQL | validate   | disabled    |

Switch profile: `SPRING_PROFILES_ACTIVE=prod` (or set in `application.yaml`).

Production environment variables:
```
DATABASE_URL=jdbc:postgresql://host:5432/dbname
DATABASE_USERNAME=user
DATABASE_PASSWORD=secret
```

---

## Database

Flyway manages all schema changes:

| Migration | Description              |
|-----------|--------------------------|
| V1        | Initial schema           |
| V2        | Add `retry_count` column |

---

## Use Cases

### UC-1: Normal Transaction Processing
A client submits a transaction with a unique `requestId` and `transactionId`. The system saves it as `RECEIVED`, transitions to `PROCESSING`, executes business logic, and returns `PROCESSED`.

### UC-2: Idempotent Retry (Same requestId)
A client retries the same request (network timeout, etc.) using the same `requestId`. The system detects the duplicate and returns HTTP 409 — no double processing occurs.

### UC-3: Business Duplicate Detection
A different system or client submits a new request for an already-processed `transactionId` (with a new `requestId`). The system returns HTTP 409 — the business transaction is not processed twice.

### UC-4: Retryable Failure
A transient downstream failure occurs. The transaction is saved as `RETRY_PENDING`. The `RetryScheduler` picks it up every 30 seconds and retries up to 3 times. On success it becomes `PROCESSED`; on exhaustion it becomes `FAILED`.

### UC-5: Permanent Failure
A non-retryable error occurs (e.g., invalid data). The transaction is immediately marked `FAILED` without retry.

### UC-6: Out-of-Order Delivery
A transaction arrives with a `sequenceNumber` lower than the last processed sequence for the same account. The system accepts it (eventual consistency strategy) and logs a warning for audit/reconciliation.

---

## Running Tests

```powershell
# Unit tests only
.\gradlew :backend:test

# Acceptance (Cucumber BDD) tests
.\gradlew :backend:acceptanceTest

# Integration tests (MockMvc)
.\gradlew :integration-tests:test

# All tests
.\gradlew :backend:test :backend:acceptanceTest :integration-tests:test
```

Test reports:
- Unit: `backend/build/reports/tests/test/index.html`
- Acceptance: `backend/build/reports/tests/acceptanceTest/index.html`
- Integration: `integration-tests/build/reports/tests/test/index.html`

---

## Design & Flow Diagram

- [Design Document](docs/DESIGN.md) — Architecture decisions, trade-offs, and production-readiness notes.
- [Flow Diagram](docs/FLOW_DIAGRAM.md) — Mermaid-based flow diagrams for all key scenarios.
