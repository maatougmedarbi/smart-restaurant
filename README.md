# Smart Restaurant

Mini-projet SOA: a food-ordering platform split into microservices that talk to each other with
**three different protocols**: REST/JSON, gRPC (with server streaming) and SOAP. Each service is a
Spring Boot 3 application (Java 17) with its own PostgreSQL database, and the whole system starts with
one `docker compose` command.

## Architecture

```mermaid
flowchart LR
    client([Client: Postman / grpcurl]) -->|"REST /api/v1 + gRPC"| gw[api-gateway<br/>nginx :8080]
    browser([Browser: web console]) -->|"HTTP: /, /api/v1, /ws, /bff/v1"| gw
    gw -->|REST| rs[restaurant-service<br/>REST :8081]
    gw -->|gRPC| os[order-service<br/>gRPC :9090, HTTP :8082]
    gw -->|SOAP| ps
    gw -->|static files| fe[web-frontend<br/>React, nginx :80]
    gw -->|"HTTP/JSON + SSE"| bff[web-bff<br/>BFF :8084]
    bff -->|gRPC| os
    os -->|"REST GET /api/v1/dishes/{id}"| rs
    os -->|"SOAP ProcessPayment"| ps[payment-service<br/>SOAP :8083]
    rs --- rdb[(restaurant-db)]
    os --- odb[(order-db)]
    ps --- pdb[(payment-db)]
```

| Service | Protocol | Role | Port(s) | Author |
|---|---|---|---|---|
| `api-gateway` | nginx (HTTP/1.1 + HTTP/2) | Single entry point: REST to restaurant, gRPC to order, SOAP to payment, `/bff` and the web console | 8080 | Maatoug Mohamed Larbi |
| `restaurant-service` | REST/JSON, OpenAPI | Restaurants, menus, dishes (CRUD, availability) | 8081 | Sajed Dhiab |
| `order-service` | gRPC (unary + server streaming) | Creates orders, checks dishes (REST), pays (SOAP), streams status changes | 9090 (gRPC), 8082 (Actuator) | Maatoug Mohamed Larbi |
| `payment-service` | SOAP, contract-first (XSD to WSDL) | Simulated payment provider, idempotent by orderId | 8083 | Sajed Dhiab |
| `restaurant-db`, `order-db`, `payment-db` | PostgreSQL 16 | One database per service, never shared | internal only | |
| `web-bff` | HTTP/JSON + Server-Sent Events, gRPC client | Backend For Frontend of the web console (see below) | 8084, internal only | Maatoug Mohamed Larbi |
| `web-frontend` | React 18 + TypeScript (static files, nginx) | Web console that drives and tests the three protocols | 80, internal only | Maatoug Mohamed Larbi |

**Creating an order:**

1. The client calls `CreateOrder` (gRPC).
2. order-service calls `GET /api/v1/dishes/{id}` on restaurant-service for each dish, to check that the dish exists, is available and belongs to the restaurant, and to read its price.
3. order-service stores the order as `PENDING`.
4. order-service calls `ProcessPayment` on payment-service (SOAP).
5. The order becomes `CONFIRMED` (payment approved), `PAYMENT_FAILED` (payment rejected) or stays `PENDING` (payment-service unavailable, handled by the fallback).

Every status change is pushed to the clients of `WatchOrder`.

Services find each other by their **Compose service name** (Docker DNS): order-service uses
`http://restaurant-service:8081` and `http://payment-service:8083/ws`.

## Quick start

Requirements: Docker Desktop (Compose v2). Nothing else: the Java code is compiled inside the images
(multi-stage Dockerfiles).

```powershell
docker compose up --build -d    # one command; the first build takes a few minutes (Maven downloads)
docker compose ps               # wait until the 9 containers are "healthy"
```

No `.env` file is needed: without one, Compose uses development defaults (the values of `.env.example`).
To choose your own passwords or ports, copy `.env.example` to `.env` (git-ignored) and edit it.
If port 8080 is already used on your machine, set `GATEWAY_PORT=8088` (or another free port) in `.env`.
Same idea for `RESTAURANT_PORT`, `ORDER_HTTP_PORT`, `PAYMENT_PORT` and `ORDER_GRPC_PORT`.

Stop: `docker compose down` (add `-v` to also delete the databases).

## Useful URLs

| What | URL |
|---|---|
| **Web console** | http://localhost:8080/ |
| Gateway health | http://localhost:8080/healthz |
| REST through the gateway | http://localhost:8080/api/v1/restaurants |
| Swagger UI (restaurant) | http://localhost:8081/swagger-ui.html |
| WSDL (payment) | http://localhost:8083/ws/payment.wsdl (also through the gateway: http://localhost:8080/ws/payment.wsdl) |
| Circuit breaker state (order) | http://localhost:8082/actuator/circuitbreakers |
| Health of each service | `http://localhost:8081/actuator/health`, `:8082`, `:8083` |
| gRPC | `localhost:8080` (through the gateway) or `localhost:9090` (direct); server reflection is enabled |

## Web console

Open **http://localhost:8080/** (or the `GATEWAY_PORT` you chose). The console is an extra on top of the
required services: it uses only their public contracts, and the core services do not depend on it.

| Page | Protocol | What it shows |
|---|---|---|
| Tableau de bord | BFF | Live architecture diagram, health and latency of every service, state of both circuit breakers (refreshed every 3 s) |
| Restaurants | REST | Full CRUD of restaurants and dishes, cuisine and availability filters, `@Valid` field errors, HTTP codes |
| Commandes | gRPC | CreateOrder with a client deadline, GetOrder, UpdateOrderStatus (allowed and forbidden transitions), live `WatchOrder` timeline |
| Paiements | SOAP | Real XML envelopes for ProcessPayment and VerifyPayment, idempotent replay, every SOAP Fault, the WSDL |
| Tests | all | 38 end-to-end scenarios of the three protocols in one click, run against the real system |

A "Journal réseau" drawer lists every call with its protocol, HTTP status, duration and full request and response.

**Why a BFF?** A browser cannot call a gRPC service directly: gRPC needs HTTP/2 with trailers, which browser
JavaScript cannot read. Instead of changing order-service, `web-bff` follows the **Backend For Frontend** pattern
(course, chapter 7, p. 243): a small Spring Boot service made for this one client. It exposes the order operations
as HTTP/JSON under `/bff/v1/orders`, calls order-service with a real gRPC client and a deadline, translates gRPC
status codes into HTTP codes (`NOT_FOUND` 404, `INVALID_ARGUMENT` 400, `FAILED_PRECONDITION` 409, `UNAVAILABLE` 503,
`DEADLINE_EXCEEDED` 504) and relays the `WatchOrder` server stream to the browser as **Server-Sent Events**.
It also aggregates the health of all services for the dashboard (`GET /bff/v1/system`). REST and SOAP need no
translation: the console calls them through the gateway like any other client. Details in `web-bff/README.md`.

To work on the console with hot reload (the stack must be running):

```powershell
cd web-frontend
npm install
$env:GATEWAY_URL = "http://localhost:8080"; npm run dev    # then open http://localhost:5173
```

## Try it

**REST** (seed data: 3 restaurants, dishes 1 to 12, dish 4 is unavailable):

```powershell
curl.exe http://localhost:8080/api/v1/restaurants
curl.exe http://localhost:8080/api/v1/restaurants/1/dishes
curl.exe http://localhost:8080/api/v1/dishes/999        # 404 with the common error JSON
```

**SOAP** (sample requests in `payment-service/requests/`):

```powershell
curl.exe -X POST http://localhost:8083/ws -H "Content-Type: text/xml; charset=utf-8" --data-binary "@payment-service/requests/process-payment.xml"
```

**gRPC**: all the main scenarios (create, get, `WatchOrder` stream, every error code, refused payments) are
in one script, run with [grpcurl](https://github.com/fullstorydev/grpcurl) (Linux, macOS or Git Bash):

```bash
bash scripts/grpc-scenarios.sh                  # or: bash scripts/grpc-scenarios.sh localhost:8088
```

Or call one RPC at a time. `-max-time` is the **client deadline** (sent to the server in the `grpc-timeout`
header): without an answer in time, the call ends with `DEADLINE_EXCEEDED`.

```bash
grpcurl -plaintext -max-time 10 localhost:8080 list
grpcurl -plaintext -max-time 10 -d '{"customer_id":"C-100","restaurant_id":1,"items":[{"dish_id":1,"quantity":2}],"payment_method":"PAYMENT_METHOD_CARD","delivery_address":"12 Rue de Carthage, Tunis"}' localhost:8080 smartrestaurant.order.v1.OrderService/CreateOrder
grpcurl -plaintext -max-time 300 -d '{"order_id":1}' localhost:8080 smartrestaurant.order.v1.OrderService/WatchOrder        # keep it open
grpcurl -plaintext -max-time 10 -d '{"order_id":1,"new_status":"ORDER_STATUS_PREPARING"}' localhost:8080 smartrestaurant.order.v1.OrderService/UpdateOrderStatus
```

Postman works too (New, gRPC, `localhost:8080`, "Use server reflection"), but its gRPC requests cannot be
exported into a collection file: that is why the gRPC scenarios are in the script.

Expected results:

| Request | Result |
|---|---|
| Normal order | `ORDER_STATUS_CONFIRMED` with a `TX-...` transaction id |
| Total above 500 TND, or `customer_id` = `BLOCKED` | `ORDER_STATUS_PAYMENT_FAILED`, a normal response and not an error |
| Dish 4 | `FAILED_PRECONDITION` |
| Unknown dish | `NOT_FOUND` |
| Dish of another restaurant | `INVALID_ARGUMENT` |

**Postman**: import `postman/smart-restaurant-sajed.postman_collection.json` (REST and SOAP, 66 tests),
then run it with the Collection Runner.

## Resilience demo

Both calls of order-service have timeouts (connect 2 s, read 3 s), a retry (3 attempts, exponential backoff)
and a circuit breaker (Resilience4j). The SOAP call also has a fallback. Retrying is safe because
payment-service is **idempotent by orderId** and the REST call is a `GET`. Details in `order-service/README.md`.

1. **Payment service down**: `docker compose stop payment-service`, then create an order and keep a
   `WatchOrder` stream open on it. The order is not lost: it stays `PENDING` ("Payment service unavailable,
   order kept pending"). After a few failed calls the circuit breaker is `OPEN` (see `/actuator/circuitbreakers`)
   and answers immediately with the fallback. Now `docker compose start payment-service`: within about 30 s
   the background job pays the order again and the stream shows `CONFIRMED` without any client action.
2. **Payment service slow**: set `PAYMENT_SIMULATED_DELAY_MS=5000` in `.env`, run
   `docker compose up -d payment-service` and `docker compose restart order-service` (resets the circuit
   breaker), then create an order. It takes about 10 s: 3 attempts that each time out after 3 s, then the
   fallback. The payment-service logs show `Idempotent replay` for the 2nd and 3rd attempts: the customer is
   charged once only. Set the value back to `0` and run `docker compose up -d payment-service` again: the order,
   still `PENDING`, becomes `CONFIRMED` with the transaction stored during the timeout.
   **Client deadline**: while the payment is slow, create an order with a short deadline (`-max-time 3`
   instead of `10` in the `CreateOrder` command above). The client stops waiting after 3 s with
   `Code: DeadlineExceeded`; the order is not lost, it is stored as `PENDING` and confirmed later.
3. **Restaurant service down**: `docker compose stop restaurant-service`, then create orders. They are refused
   with `UNAVAILABLE` (an order cannot be checked without its dishes); after a few failures the `restaurant`
   circuit breaker is `OPEN` and the answer comes back at once. Restore with
   `docker compose start restaurant-service`.

## Contracts (written before the code)

| Contract | File |
|---|---|
| REST (OpenAPI 3) | `contracts/openapi/restaurant-v1.yaml` |
| SOAP (XSD + WSDL) | `contracts/soap/payment.xsd`, `contracts/soap/payment.wsdl` |
| gRPC (Protocol Buffers) | `contracts/proto/order.proto` |

## Tests

Each service has its own unit and integration tests. They run on H2 or mocks, so no Docker is needed:

```powershell
mvn -f restaurant-service/pom.xml test
mvn -f payment-service/pom.xml test
mvn -f order-service/pom.xml test
mvn -f web-bff/pom.xml test        # BFF against an in-process fake gRPC order service
```

The web console is type-checked and built with `npm run build` (in `web-frontend/`, also done by its
Dockerfile), and its "Tests" page runs the end-to-end scenarios against the running system.

## Repository layout

```
api-gateway/          nginx.conf + Dockerfile
restaurant-service/   REST service (README inside)
order-service/        gRPC service (README inside)
payment-service/      SOAP service (README inside, sample SOAP requests in requests/)
web-bff/              Backend For Frontend of the web console (README inside)
web-frontend/         web console (React + TypeScript + Vite)
contracts/            OpenAPI, XSD/WSDL, proto
postman/              Postman collection (REST + SOAP)
scripts/              grpcurl script with the main gRPC scenarios
docs/                 report (French): docs/rapport/Rapport-Smart-Restaurant.pdf, built from rapport.md
docker-compose.yml    the whole system
.env.example          every configuration variable with its default (copy it to .env to change them)
```
