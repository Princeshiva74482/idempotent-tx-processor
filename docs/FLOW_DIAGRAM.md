# Data Flow Diagrams — Idempotent Transaction Processor

All diagrams use [Mermaid](https://mermaid.js.org/) swimlane syntax. Render them in GitHub, GitLab, or any Mermaid-compatible viewer.

---

## 1. Happy Path — New Transaction Submission

```mermaid
sequenceDiagram
    box rgb(220,240,255) Client Layer
        participant U as User / Frontend
    end
    box rgb(220,255,220) API Layer
        participant CTL as TransactionController
    end
    box rgb(255,255,220) Business Layer
        participant F as TransactionFacade
    end
    box rgb(255,235,210) Data Layer
        participant R as TransactionRepository
        participant DB as Database (H2 / PostgreSQL)
    end

    U->>CTL: POST /api/v1/transactions<br/>{requestId, transactionId, accountId, amount, ...}
    CTL->>F: process(TransactionRequest)
    F->>R: findByRequestId(requestId)
    R-->>F: empty — no duplicate
    F->>R: findByTransactionId(transactionId)
    R-->>F: empty — no business duplicate
    F->>R: findTopByAccountId (sequence check)
    R-->>F: last sequenceNumber (or empty)
    Note over F: sequenceNumber OK — proceed
    F->>R: save(status=RECEIVED)
    R->>DB: INSERT transaction
    F->>R: save(status=PROCESSING)
    R->>DB: UPDATE status
    F->>F: simulateProcessing()
    F->>R: save(status=PROCESSED)
    R->>DB: UPDATE status
    F-->>CTL: TransactionResponse
    CTL-->>U: 201 Created {status: PROCESSED}
```

---

## 2. Duplicate Request Detection (Same requestId — Idempotent Repeat)

```mermaid
sequenceDiagram
    box rgb(220,240,255) Client Layer
        participant U as User / Frontend
    end
    box rgb(220,255,220) API Layer
        participant CTL as TransactionController
    end
    box rgb(255,255,220) Business Layer
        participant F as TransactionFacade
    end
    box rgb(255,235,210) Data Layer
        participant R as TransactionRepository
    end

    U->>CTL: POST /api/v1/transactions<br/>{requestId: "REQ-001", transactionId: "TXN-001"}
    CTL->>F: process(TransactionRequest)
    F->>R: findByRequestId("REQ-001")
    R-->>F: Transaction found (status: PROCESSED)
    Note over F: Same requestId detected!<br/>Throw DuplicateTransactionException
    F-->>CTL: DuplicateTransactionException
    CTL-->>U: 409 Conflict<br/>{error: "Duplicate Transaction", message: "requestId already processed"}
```

---

## 3. Business Duplicate Detection (Same transactionId, Different requestId)

```mermaid
sequenceDiagram
    box rgb(220,240,255) Client Layer
        participant U as User / Frontend
    end
    box rgb(220,255,220) API Layer
        participant CTL as TransactionController
    end
    box rgb(255,255,220) Business Layer
        participant F as TransactionFacade
    end
    box rgb(255,235,210) Data Layer
        participant R as TransactionRepository
    end

    U->>CTL: POST /api/v1/transactions<br/>{requestId: "REQ-002", transactionId: "TXN-001"}
    CTL->>F: process(TransactionRequest)
    F->>R: findByRequestId("REQ-002")
    R-->>F: empty — new requestId
    F->>R: findByTransactionId("TXN-001")
    R-->>F: Transaction found (already PROCESSED)
    Note over F: Same transactionId detected!<br/>Throw DuplicateTransactionException
    F-->>CTL: DuplicateTransactionException
    CTL-->>U: 409 Conflict<br/>{error: "Duplicate Transaction", message: "transactionId already exists"}
```

---

## 4. Retry Flow — Transient Failure & Scheduler Recovery

```mermaid
sequenceDiagram
    box rgb(220,240,255) Client Layer
        participant U as User / Frontend
    end
    box rgb(220,255,220) API Layer
        participant CTL as TransactionController
    end
    box rgb(255,255,220) Business Layer
        participant F as TransactionFacade
    end
    box rgb(255,235,210) Data Layer
        participant R as TransactionRepository
        participant DB as Database
    end
    box rgb(245,220,255) Scheduler Layer
        participant S as RetryScheduler
    end

    U->>CTL: POST /api/v1/transactions<br/>{transactionId: "RETRY_ME", ...}
    CTL->>F: process(TransactionRequest)
    F->>R: save(status=RECEIVED)
    R->>DB: INSERT
    F->>R: save(status=PROCESSING)
    R->>DB: UPDATE
    F->>F: simulateProcessing() — throws RuntimeException
    F->>R: save(status=RETRY_PENDING, retryCount=0)
    R->>DB: UPDATE
    F-->>CTL: TransactionResponse
    CTL-->>U: 201 Created {status: RETRY_PENDING}

    Note over S,DB: 30 seconds later — Scheduler triggers

    S->>F: retryPendingTransactions()
    F->>R: findByStatus(RETRY_PENDING)
    R-->>F: [Transaction{retryCount=0}]
    F->>R: save(status=PROCESSING, retryCount=1)
    F->>F: simulateProcessing() — throws again
    F->>R: save(status=RETRY_PENDING, retryCount=1)

    Note over S,DB: After MAX_RETRY_ATTEMPTS (3) exceeded

    S->>F: retryPendingTransactions()
    F->>R: findByStatus(RETRY_PENDING)
    R-->>F: [Transaction{retryCount=3}]
    Note over F: retryCount >= MAX — give up
    F->>R: save(status=FAILED)
    R->>DB: UPDATE
```

---

## 5. Out-of-Order Transaction Detection

```mermaid
sequenceDiagram
    box rgb(220,240,255) Client Layer
        participant U as User / Frontend
    end
    box rgb(220,255,220) API Layer
        participant CTL as TransactionController
    end
    box rgb(255,255,220) Business Layer
        participant F as TransactionFacade
    end
    box rgb(255,235,210) Data Layer
        participant R as TransactionRepository
        participant DB as Database
    end

    U->>CTL: POST /api/v1/transactions<br/>{accountId: "ACC-1", sequenceNumber: 3}
    CTL->>F: process(TransactionRequest)
    F->>R: findByRequestId — empty
    F->>R: findByTransactionId — empty
    F->>R: findTopByAccountId("ACC-1")
    R-->>F: lastTransaction{sequenceNumber: 10}
    Note over F: sequenceNumber 3 <= last 10<br/>⚠ Out-of-order! Log WARNING<br/>Accept-and-log strategy — continue
    F->>R: save(status=RECEIVED)
    R->>DB: INSERT
    F->>R: save(status=PROCESSING)
    F->>F: simulateProcessing()
    F->>R: save(status=PROCESSED)
    R->>DB: UPDATE
    F-->>CTL: TransactionResponse
    CTL-->>U: 201 Created {status: PROCESSED}
```

---

## 6. Transaction State Machine

```mermaid
stateDiagram-v2
    [*] --> RECEIVED : Client submits transaction
    RECEIVED --> PROCESSING : Facade begins processing
    PROCESSING --> PROCESSED : simulateProcessing() success
    PROCESSING --> RETRY_PENDING : Transient failure (retryable)
    PROCESSING --> FAILED : Permanent failure (non-retryable)
    RETRY_PENDING --> PROCESSING : RetryScheduler picks up (retryCount++)
    RETRY_PENDING --> FAILED : retryCount >= MAX_RETRY_ATTEMPTS
    PROCESSED --> [*]
    FAILED --> [*]
```

---

## 7. Full System Data Flow (Swimlane Overview)

```mermaid
flowchart TD
    subgraph CLIENT["🖥️ Client Layer (React Frontend :5173)"]
        U1[Submit Transaction Form]
        U2[View Transactions Table]
        U3[Search by Transaction ID]
        U4[View Summary Tiles]
    end

    subgraph API["🔌 API Layer (TransactionController :8082)"]
        A1[POST /api/v1/transactions]
        A2[GET /api/v1/transactions]
        A3[GET /api/v1/transactions/:id]
        A4[GET /api/v1/transactions/summary]
    end

    subgraph BUSINESS["⚙️ Business Layer (TransactionFacade)"]
        B1{requestId exists?}
        B2{transactionId exists?}
        B3{sequenceNumber in order?}
        B4[Save RECEIVED]
        B5[Save PROCESSING]
        B6[simulateProcessing]
        B7{Success?}
        B8[Save PROCESSED]
        B9[Save RETRY_PENDING]
        B10[Save FAILED]
    end

    subgraph SCHEDULER["⏰ Scheduler Layer (RetryScheduler every 30s)"]
        S1[findByStatus RETRY_PENDING]
        S2{retryCount >= MAX?}
        S3[Increment retryCount → PROCESSING]
    end

    subgraph DATA["🗄️ Data Layer (TransactionRepository + DB)"]
        D1[(H2 / PostgreSQL)]
    end

    U1 --> A1
    U2 --> A2
    U3 --> A3
    U4 --> A4

    A1 --> B1
    B1 -- Yes --> E1[409 Duplicate requestId]
    B1 -- No --> B2
    B2 -- Yes --> E2[409 Duplicate transactionId]
    B2 -- No --> B3
    B3 -- Out of order --> W1[⚠ Log WARNING — continue]
    B3 -- In order --> B4
    W1 --> B4
    B4 --> B5 --> B6 --> B7
    B7 -- Success --> B8
    B7 -- Retryable error --> B9
    B7 -- Permanent error --> B10

    B8 --> D1
    B9 --> D1
    B10 --> D1

    S1 --> D1
    D1 --> S2
    S2 -- Yes --> B10
    S2 -- No --> S3 --> B6

    A2 --> D1
    A3 --> D1
    A4 --> D1
```

---

## 8. Frontend Interaction Data Flow

```mermaid
sequenceDiagram
    box rgb(220,240,255) User
        participant U as User
    end
    box rgb(220,255,220) Frontend (React :5173)
        participant FE as App.jsx
    end
    box rgb(255,255,220) Backend API (:8082)
        participant BE as TransactionController
    end

    U->>FE: Opens application
    FE->>BE: GET /api/v1/transactions
    BE-->>FE: [] or [transactions...]
    FE->>BE: GET /api/v1/transactions/summary
    BE-->>FE: {PROCESSED: N, FAILED: N, ...}
    FE-->>U: Render summary tiles + transactions table

    U->>FE: Fills form and clicks Submit
    FE->>BE: POST /api/v1/transactions {requestId, transactionId, ...}
    alt 201 Created
        BE-->>FE: {status: PROCESSED, ...}
        FE->>BE: GET /api/v1/transactions (refresh)
        BE-->>FE: updated list
        FE-->>U: ✅ Success message + updated table
    else 409 Conflict
        BE-->>FE: {error: "Duplicate Transaction"}
        FE-->>U: ⚠️ Duplicate warning — no new row
    else 400 Bad Request
        BE-->>FE: {errors: [...]}
        FE-->>U: ❌ Validation error message
    end

    U->>FE: Enters Transaction ID + clicks Search
    FE->>BE: GET /api/v1/transactions/{id}
    alt Found
        BE-->>FE: TransactionResponse
        FE-->>U: Display transaction details panel
    else Not Found
        BE-->>FE: 404 Not Found
        FE-->>U: "Transaction not found" message
    end
```
