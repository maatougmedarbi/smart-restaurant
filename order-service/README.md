# Order Service (gRPC)

Creates orders, tracks their status and streams status changes in real time. It is the only service that
calls the two others:

- **REST** to the Restaurant Service (`GET /api/v1/dishes/{id}`): check each dish and read its price
- **SOAP** to the Payment Service (`ProcessPayment`): pay the order

Contract: `contracts/proto/order.proto` (copy in `src/main/proto/`, keep identical). The Java classes are
generated from it at build time (`protobuf-maven-plugin`).

| Port | Use |
|------|-----|
| 9090 | gRPC (server reflection and `grpc.health.v1` enabled) |
| 8082 | HTTP Actuator: `/actuator/health`, `/actuator/circuitbreakers` |

## RPCs

| RPC | Type | What it does |
|---|---|---|
| `CreateOrder` | unary | validates the request and the dishes (REST), computes the total, stores the order, pays (SOAP) |
| `GetOrder` | unary | reads one order |
| `UpdateOrderStatus` | unary | moves the order forward: `CONFIRMED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED`, or `CANCELLED` |
| `WatchOrder` | server streaming | sends the current status, then every change, and ends on `DELIVERED`, `CANCELLED` or `PAYMENT_FAILED` |

Order status after `CreateOrder`:

| Status | When |
|---|---|
| `CONFIRMED` | payment `APPROVED` |
| `PAYMENT_FAILED` | payment `REJECTED` (amount above the maximum, customer `BLOCKED`) or SOAP fault |
| `PENDING` | payment-service unreachable or too slow: the fallback keeps the order, and a background job pays it later (see below) |

Errors are mapped to gRPC status codes (one `@GrpcAdvice`):

| Code | When |
|---|---|
| `INVALID_ARGUMENT` | empty order, quantity <= 0, missing field, dish of another restaurant |
| `NOT_FOUND` | unknown order or dish |
| `FAILED_PRECONDITION` | dish not available, forbidden status transition |
| `UNAVAILABLE` | Restaurant Service down, answering 5xx or too slow (timeout), or its circuit breaker is open |
| `INTERNAL` | unexpected error (details only in the logs) |

A client that sets a deadline gets `DEADLINE_EXCEEDED` from gRPC itself when the deadline expires.
Client deadlines are used in `scripts/grpc-scenarios.sh` (`grpcurl -max-time`, 10 s per call, 60 s for the
stream) and in `OrderGrpcIntegrationTest` (`withDeadlineAfter`).

## Resilience (Resilience4j)

Timeouts on every network call: connect 2 s, read 3 s. Both calls also have a retry and a circuit breaker
(opens when 50 % of the last 4 calls failed, stays open 10 s, then lets 1 test call through).

| | SOAP call to payment-service | REST call to restaurant-service |
|---|---|---|
| Retry | 3 attempts, backoff 300 ms, 600 ms | 3 attempts, backoff 200 ms, 400 ms |
| Why retrying is safe | the Payment Service is idempotent by orderId | `GET` is idempotent |
| When it still fails | fallback: the order stays `PENDING` | `UNAVAILABLE` (the order cannot be checked without the dish) |
| Not a failure | `REJECTED` payment, SOAP fault (business errors) | 404 (unknown dish) |

**Automatic retry of PENDING orders.** Every 15 s, `PendingPaymentRetryJob` pays again the orders that are
still `PENDING` and were created more than 30 s ago (younger ones may still be in the middle of `CreateOrder`).
When the Payment Service is back, they become `CONFIRMED` (or `PAYMENT_FAILED`) and the `WatchOrder` streams
receive the new status. An order already paid during a timeout gets its stored transaction back: never a second
charge. A round stops at the first order that still cannot be paid, and an order that changed meanwhile (for
example cancelled) is never overwritten.

## Configuration (environment variables)

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8082` | HTTP port (Actuator) |
| `GRPC_PORT` | `9090` | gRPC port |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | none | PostgreSQL of the order service |
| `RESTAURANT_SERVICE_URL` | `http://localhost:8081` | in Docker: `http://restaurant-service:8081` |
| `PAYMENT_SERVICE_URL` | `http://localhost:8083/ws` | in Docker: `http://payment-service:8083/ws` |
| `RESTAURANT_CONNECT_TIMEOUT_MS` / `RESTAURANT_READ_TIMEOUT_MS` | `2000` / `3000` | timeouts of the REST call |
| `PAYMENT_CONNECT_TIMEOUT_MS` / `PAYMENT_READ_TIMEOUT_MS` | `2000` / `3000` | timeouts of the SOAP call |
| `ORDER_PENDING_RETRY_ENABLED` | `true` | automatic retry of the `PENDING` orders |
| `ORDER_PENDING_RETRY_INTERVAL_MS` / `ORDER_PENDING_RETRY_MIN_AGE_MS` | `15000` / `30000` | one round every 15 s, only orders older than 30 s |

## Build, test, run

```bash
mvn test       # unit tests (mocks) + in-process gRPC tests + resilience tests, no database needed
mvn package    # builds the jar
```

Run locally without Docker: Spring profile `local` (in-memory H2). The whole system: `docker compose up --build`
from the repository root (see the root README).
