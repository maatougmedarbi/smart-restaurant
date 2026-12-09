# web-bff (Backend For Frontend)

Small Spring Boot service (Java 17) made for one client: the web console. A browser cannot call gRPC
directly (gRPC needs HTTP/2 with trailers, which browser JavaScript cannot read), so web-bff exposes the
order operations of `order-service` as HTTP/JSON and calls `order-service` with a real gRPC client.
This is the Backend For Frontend pattern (course, chapter 7, p. 243). The service is **stateless**: it stores
nothing and owns no database.

It is reached only through the API Gateway (`/bff/...`) and publishes no port of its own.

## Endpoints

| HTTP | gRPC call | Success |
|---|---|---|
| `POST /bff/v1/orders` | `CreateOrder` | `201` + `Location` |
| `GET /bff/v1/orders/{orderId}` | `GetOrder` | `200` |
| `PATCH /bff/v1/orders/{orderId}/status` with `{"status":"PREPARING"}` | `UpdateOrderStatus` | `200` |
| `GET /bff/v1/orders/{orderId}/events` | `WatchOrder` (server streaming) | `text/event-stream` |
| `GET /bff/v1/system` | none (HTTP health checks) | `200` |

- The unary calls accept an optional `?deadlineMs=` (100 to 60000, default 15000): it becomes the **gRPC
  deadline** of the call. A value outside these bounds is refused with `400` before any gRPC call.
- Enum values are sent without their proto prefix: `CARD`, `CASH`, `WALLET`; `PENDING`, `CONFIRMED`, ...
- `/events` relays the gRPC stream as Server-Sent Events: one `status` event per status change, then `end`
  when the order reaches a final status, or `error` (`{"grpcStatus":..., "message":...}`) if the stream fails.
  When the browser disconnects, the gRPC call is cancelled.
- `/system` checks the health of the gateway and of the three services in parallel (connect 1 s, read 2 s) and
  reads the two circuit breakers of order-service from `/actuator/circuitbreakers`.

## Errors

gRPC status codes become HTTP codes, with the original code kept in the body:

| gRPC | HTTP |
|---|---|
| `INVALID_ARGUMENT`, `OUT_OF_RANGE` | 400 |
| `NOT_FOUND` | 404 |
| `FAILED_PRECONDITION`, `ALREADY_EXISTS`, `ABORTED` | 409 |
| `UNAVAILABLE` | 503 |
| `DEADLINE_EXCEEDED` | 504 |
| anything else | 502 |

```json
{"timestamp":"...","status":409,"error":"Conflict","message":"Dish 4 is not available",
 "grpcStatus":"FAILED_PRECONDITION","path":"/bff/v1/orders"}
```

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `SERVER_PORT` | `8084` | HTTP port |
| `ORDER_GRPC_TARGET` | `localhost:9090` | gRPC address of order-service |
| `BFF_GRPC_DEADLINE_MS` | `15000` | default deadline of the unary calls |
| `BFF_WATCH_DEADLINE_MS` | `1800000` | deadline of a `WatchOrder` stream (30 min) |
| `GATEWAY_URL`, `RESTAURANT_SERVICE_URL`, `ORDER_SERVICE_HTTP_URL`, `PAYMENT_SERVICE_HTTP_URL` | `http://localhost:8080` ... `8083` | targets of the health checks |

The gRPC client classes are generated at build time from `src/main/proto/order.proto`, a copy of
`contracts/proto/order.proto`.

## Tests

```powershell
mvn -f web-bff/pom.xml test
```

The integration tests start the BFF on a random port in front of an in-process fake `OrderService`
(real gRPC server on a random port) and check the JSON mapping, the status code translation, the deadline
handling and the SSE stream.
