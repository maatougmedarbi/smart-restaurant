# order-service (gRPC)

Creates orders, tracks their status and streams status changes in real time.
Contract: `contracts/proto/order.proto` (copy in `src/main/proto/`, keep identical).

| Port | Use |
|------|-----|
| 9090 | gRPC |
| 8082 | HTTP (Actuator: `/actuator/health`) |

Environment variables: `DB_URL`, `DB_USER`, `DB_PASSWORD`, `SERVER_PORT` (8082), `GRPC_PORT` (9090).

Run locally without Docker: Spring profile `local` (in-memory H2).
