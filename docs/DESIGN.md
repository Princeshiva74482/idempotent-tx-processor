# Design Document — Idempotent Transaction Processor

## 1. Problem Statement

Financial systems must guarantee that a transaction is processed **exactly once**, even when:
- The client retries due to network timeouts
- The same business event is submitted by multiple systems
- Messages arrive out of order
- Downstream services fail transiently

This system solves these challenges with a robust idempotency and retry strategy.

---

## 2. Architecture Decisions

### 2.1 Layered Architecture

```
HTTP Request
    │
    ▼
TransactionController       ← REST layer, input validation, HTTP semantics
    │
    ▼
TransactionFacade           ← Business logic, idempotency checks, state machine
    │
    ▼
TransactionRepository       ← Data access (JPA), custom queries
    │
    ▼
Transaction (Entity)        ← Persistent state, optimistic locking (@Version)
```

**Why Facade instead of Service?**
The term "Facade" better reflects the intent: it is the single entry point for all transaction operations, hiding the complexity of idempotency checks, ordering validation, and state transitions from the controller.

### 2.2 Two-Level Idempotency

| Level          | Key            | Behaviour on duplicate        |
|----------------|----------------|-------------------------------|
| Request-level  | `requestId`    | HTTP 409 — no reprocessing    |
| Business-level | `transactionId`| HTTP 409 — business duplicate |

**Trade-off:** Using HTTP 409 (CONFLICT) instead of silently returning 200 makes the duplicate explicit to the caller, enabling proper client-side handling (e.g., UI warning, alerting).

### 2.3 Transaction State Machine

```
[RECEIVED] ──► [PROCESSING] ──► [PROCESSED]
                    │
                    ├──► [RETRY_PENDING] ──► [PROCESSING] (retry loop)
                    │         │
                    │         └──► [FAILED] (max retries exceeded)
                    │
                    └──► [FAILED] (non-retryable error)
```

**Why RECEIVED before PROCESSING?**
Persisting as `RECEIVED` first ensures the transaction is durably recorded before any processing begins. If the JVM crashes between `RECEIVED` and `PROCESSING`, the record exists and can be reconciled. This is the "write-ahead" pattern.

### 2.4 Optimistic Locking

The `Transaction` entity uses `@Version` (optimistic locking). This prevents lost updates in concurrent scenarios (e.g., two threads processing the same retry simultaneously) without the overhead of pessimistic database locks.

### 2.5 Retry Strategy

- **Scheduler-based polling** (not event-driven) for simplicity and reliability.
- `retryCount` field tracks attempts; `MAX_RETRY_ATTEMPTS = 3` caps the loop.
- Configurable delay via `app.retry.fixed-delay-ms` (default: 30 seconds).
- Retryable vs non-retryable distinction: `RuntimeException` → retryable; `IllegalArgumentException` → permanent failure.

**Trade-off:** Polling adds latency (up to 30s before retry). An event-driven approach (e.g., Spring Events or a message queue) would be faster but adds infrastructure complexity. For this assessment, polling is the right balance.

### 2.6 Out-of-Order Strategy: Accept and Log

**Decision:** Accept out-of-order transactions and log a warning.

**Rationale:**
- Rejecting out-of-order transactions would require buffering, which adds statefulness and complexity.
- For financial reconciliation, the `sequenceNumber` is stored and can be used by downstream systems to reorder if needed.
- A stricter strategy (reject or buffer) can be introduced via a feature flag in a future iteration.

### 2.7 Security

- Spring Security configured to permit `/api/**`, `/swagger-ui/**`, `/h2-console/**` without authentication.
- CSRF disabled for stateless REST API.
- H2 console frame options set to `sameOrigin` for dev profile only.
- In production, authentication (JWT/OAuth2) should be added in front of the API.

### 2.8 Database Migrations (Flyway)

All schema changes are versioned SQL scripts under `db/migration/`. This ensures:
- Reproducible schema across environments
- Safe rollout in production (no `ddl-auto: create-drop`)
- Audit trail of schema evolution

---

## 3. Package Structure Rationale

| Package      | Responsibility                                              |
|--------------|-------------------------------------------------------------|
| `config`     | Spring beans, security, OpenAPI, scheduler                  |
| `controller` | HTTP layer — maps requests/responses, delegates to facade   |
| `entity`     | JPA entities and enums — pure data model                    |
| `exception`  | Custom exceptions and global exception handler              |
| `facade`     | Business logic — idempotency, state transitions, retry      |
| `mapper`     | MapStruct mappers — entity ↔ DTO conversion                 |
| `repository` | Spring Data JPA interfaces + custom query methods           |
| `dto`        | Request and response DTOs — API contract                    |

---

## 4. Production Readiness Checklist

| Concern                  | Implementation                                              |
|--------------------------|-------------------------------------------------------------|
| Idempotency              | Two-level (requestId + transactionId)                       |
| Duplicate detection      | HTTP 409 with descriptive message                           |
| Optimistic locking       | `@Version` on entity                                        |
| Retry with cap           | `RetryScheduler` + `retryCount` + `MAX_RETRY_ATTEMPTS`      |
| State machine            | RECEIVED → PROCESSING → PROCESSED/FAILED/RETRY_PENDING      |
| Schema migrations        | Flyway versioned SQL                                        |
| Multi-environment config | Spring profiles (dev/H2, prod/PostgreSQL)                   |
| API documentation        | SpringDoc OpenAPI 3 + Swagger UI                            |
| Input validation         | `@Valid` + Bean Validation on DTOs                          |
| Sensitive data masking   | accountId masked in logs (last 4 chars only)                |
| Error handling           | `GlobalExceptionHandler` with structured error responses    |
| Test coverage            | Unit (JUnit/Mockito) + Acceptance (Cucumber) + Integration  |
| Frontend                 | React SPA with real-time summary, form validation, search   |

---

## 5. Known Limitations & Future Improvements

| Limitation                          | Future Improvement                                      |
|-------------------------------------|---------------------------------------------------------|
| Retry uses polling (30s latency)    | Replace with Spring Events or message queue (Kafka/SQS) |
| No authentication on API            | Add JWT/OAuth2 Spring Security filter                   |
| Out-of-order: accept-and-log only   | Add configurable reject/buffer strategy                 |
| Single-node scheduler               | Use distributed lock (ShedLock) for multi-instance      |
| No metrics/tracing                  | Add Micrometer + Prometheus + distributed tracing       |
| H2 is in-memory (data lost on restart) | Use file-based H2 or PostgreSQL for dev persistence  |

---

## 6. Technology Choices

| Choice                  | Reason                                                        |
|-------------------------|---------------------------------------------------------------|
| Spring Boot 3 / Java 21 | Industry standard, virtual threads ready, LTS                 |
| MapStruct               | Compile-time mapping, no reflection overhead                  |
| Flyway                  | Versioned, auditable schema management                        |
| H2 (dev) / PostgreSQL   | Fast local dev without Docker; production-grade RDBMS         |
| Cucumber BDD            | Acceptance tests readable by non-technical stakeholders       |
| React + Vite            | Fast HMR, modern tooling, lightweight for a demo frontend     |
