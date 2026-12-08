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
| `PENDING` | payment-service unreachable or too slow: the fallback keeps the order |

Errors are mapped to gRPC status codes (one `@GrpcAdvice`):

| Code | When |
|---|---|
| `INVALID_ARGUMENT` | empty order, quantity <= 0, missing field, dish of another restaurant |
| `NOT_FOUND` | unknown order or dish |
| `FAILED_PRECONDITION` | dish not available, forbidden status transition |
| `UNAVAILABLE` | Restaurant Service down, answering 5xx or too slow (timeout) |
| `INTERNAL` | unexpected error (details only in the logs) |

A client that sets a deadline gets `DEADLINE_EXCEEDED` from gRPC itself when the deadline expires.

## Resilience (Resilience4j, on the SOAP call)

- timeouts on every network call: connect 2 s, read 3 s
- retry: 3 attempts, exponential backoff (300 ms, 600 ms). Retrying is safe because the Payment Service is
  idempotent by orderId
- circuit breaker: opens when 50 % of the last 4 calls failed, stays open 10 s
- fallback: the order stays `PENDING` instead of failing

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

## Build, test, run

```bash
mvn test       # unit tests (mocks) + in-process gRPC tests + resilience tests, no database needed
mvn package    # builds the jar
```

Run locally without Docker: Spring profile `local` (in-memory H2). The whole system: `docker compose up --build`
from the repository root (see the root README).
