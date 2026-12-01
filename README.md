# payment-idempotency-settlement

[![CI](https://github.com/JangYS0/payment-idempotency-settlement/actions/workflows/ci.yml/badge.svg)](https://github.com/JangYS0/payment-idempotency-settlement/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-1e293b?style=flat-square)
![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-166534?style=flat-square)
![License: MIT](https://img.shields.io/badge/license-MIT-blue?style=flat-square)

> **금융 결제·정산 도메인 레퍼런스 아키텍처 (Java 21 / Spring Boot / JPA)**  
> 대규모 결제 트래픽 환경에서 **중복 승인 차단(Idempotency)**, **DB 커넥션 고갈 방지(트랜잭션 범위 최소화)**, **외부 PG 타임아웃 시 망취소(자동 보상)**, **복합 인덱스 기반 일일 정산 대사**를 구현한 레퍼런스 프로젝트입니다.

A production-oriented Java 21 / Spring Boot reference implementation demonstrating financial payment integrity and decoupled settlement reconciliation:

1. **DB-Backed Idempotency & Payload Fingerprinting**
   - Enforces unique `idempotency_key` constraint (`uk_payment_idempotency_key`) combined with a canonical **SHA-256 `request_hash`**.
   - Concurrent duplicate requests with identical payloads serialize cleanly without issuing a second PG call; reusing a key with tampered amount/order returns HTTP `409 Conflict` (`IdempotencyConflictException`).
2. **Transaction-Scope Minimization (Zero External I/O Inside `@Transactional`)**
   - `PaymentApprovalService` intentionally holds **no outer `@Transactional` boundary**.
   - Only Phase 1 (`PENDING` reservation) and Phase 3 (terminal commit) use short `REQUIRES_NEW` transactions via `PaymentTransactionHandler`, preventing slow PG HTTP calls from exhausting HikariCP connections.
3. **PG Timeout Auto-Compensation (Net-Cancel / 망취소)**
   - On `PgTimeoutException`, executes bounded retries of `cancelByIdempotencyKey` and records `COMPENSATED`; if net-cancel retries also fail, flags the order as `RECONCILIATION_REQUIRED` for back-office / batch intervention.
4. **Decoupled Daily Settlement Reconciliation**
   - Scans unsettled `APPROVED` rows in bounded pages backed by composite index `idx_payment_status_settled_approved_at (status, settled, approved_at)`.
   - Uses `BigDecimal` (`RoundingMode.HALF_UP`) to compute merchant gross/fee/net ledgers (`SettlementLedger`) with idempotent re-run protection (`uk_settlement_merchant_date`).

---

## Architecture & Transaction Split

```mermaid
sequenceDiagram
    autonumber
    participant Client
    participant Controller as PaymentController
    participant Service as PaymentApprovalService (No TX)
    participant TxHandler as PaymentTransactionHandler (REQUIRES_NEW)
    participant DB as RDBMS (payment_orders)
    participant PG as PaymentGatewayClient

    Client->>Controller: POST /api/v1/payments (Idempotency-Key)
    Controller->>Service: approve(key, request)

    rect rgb(241, 245, 249)
        Note over Service,DB: Phase 1 — Short Reservation TX
        Service->>TxHandler: reservePending(key, sha256Hash, ...)
        TxHandler->>DB: INSERT PENDING (uk_payment_idempotency_key)
        alt Concurrent Duplicate Request
            DB-->>TxHandler: DataIntegrityViolationException
            TxHandler-->>Service: Poll briefly & return replayed result (or 409 if hash differs)
        end
    end

    Note over Service,PG: Phase 2 — External PG Call (No DB Connection Held!)
    Service->>PG: approve(key, merchantId, orderId, amount, currency)

    alt PG Approved
        rect rgb(240, 253, 244)
            Note over Service,DB: Phase 3A — Short Commit TX
            Service->>TxHandler: markApproved(id, pgTxId, approvedAt)
            TxHandler->>DB: UPDATE status = APPROVED
        end
    else PG Read Timeout
        Service->>PG: cancelByIdempotencyKey(key) [Net-Cancel Retry]
        rect rgb(254, 242, 242)
            Note over Service,DB: Phase 3B — Compensation TX
            alt Net-Cancel Succeeded
                Service->>TxHandler: markCompensated(id, reason)
            else Net-Cancel Failed
                Service->>TxHandler: markReconciliationRequired(id, detail)
            end
        end
    end
```

---

## Schema & Composite Index Design

| Table | Constraint / Index | Columns | Purpose |
|---|---|---|---|
| `payment_orders` | `uk_payment_idempotency_key` (UNIQUE) | `idempotency_key` | Atomic deduplication even under multi-thread / multi-instance bursts |
| `payment_orders` | `idx_payment_status_settled_approved_at` | `status, settled, approved_at` | Eliminates full-table scans in daily settlement batch (`APPROVED` + `settled = false` + window) |
| `payment_orders` | `idx_payment_merchant_created_at` | `merchant_id, created_at` | Merchant inquiry & back-office pagination |
| `settlement_ledgers` | `uk_settlement_merchant_date` (UNIQUE) | `merchant_id, settlement_date` | Prevents duplicate daily payout ledgers per merchant |

---

## REST API

| Method | Endpoint | Headers / Params | Description |
|---|---|---|---|
| `POST` | `/api/v1/payments` | `Idempotency-Key` | Reserve, call PG, and commit approval (or auto-compensate on timeout) |
| `GET` | `/api/v1/payments/{id}` | — | Query current payment state |
| `POST` | `/api/v1/payments/{id}/cancel` | `?reason=...` | Cancel unsettled `APPROVED` payment |
| `POST` | `/api/v1/settlements/run` | `?date=YYYY-MM-DD` | Execute idempotent daily settlement batch |
| `GET` | `/api/v1/settlements` | `?date=YYYY-MM-DD` | Fetch daily merchant settlement ledgers |

---

## Verification

```bash
# Run full concurrency, net-cancel compensation, MockMvc REST, and settlement batch tests
./mvnw test
```

Key test suites:
- [`PaymentConcurrencyIntegrationTest`](src/test/java/com/jangys/payment/PaymentConcurrencyIntegrationTest.java): 16-thread `CountDownLatch` burst duplicate test (asserts PG called **once**, 1 DB row, 15 replays), HTTP `409` payload mismatch conflict, PG timeout auto net-cancel (`COMPENSATED`), net-cancel failure fallback (`RECONCILIATION_REQUIRED`), and `MockMvc` end-to-end replay.
- [`SettlementBatchIntegrationTest`](src/test/java/com/jangys/payment/SettlementBatchIntegrationTest.java): Multi-merchant `BigDecimal` fee/net aggregation, exclusion of non-approved / out-of-window rows, and idempotent re-run verification.
