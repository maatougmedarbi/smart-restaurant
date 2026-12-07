# Payment Service (SOAP)

Simulates an external / legacy payment provider for Smart Restaurant. It exposes a **SOAP** web service built
**contract-first**: the XSD (`src/main/resources/xsd/payment.xsd`, identical to `contracts/soap/payment.xsd`) is the
source of truth, the Java classes are generated from it at build time, and the WSDL is generated from it at runtime.

| Item | Value |
|---|---|
| SOAP endpoint | `POST http://localhost:8083/ws` (in Docker: `http://payment-service:8083/ws`) |
| WSDL | `GET http://localhost:8083/ws/payment.wsdl` (saved in `contracts/soap/payment.wsdl`) |
| Namespace | `http://smartrestaurant.com/payment` |
| Port type / operations | `PaymentPort`: `ProcessPayment`, `VerifyPayment` |
| Health | `GET http://localhost:8083/actuator/health` |

## Business rules

- **ProcessPayment**: amount > `PAYMENT_MAX_AMOUNT` (default 500) or customerId `BLOCKED` gives status `REJECTED`
  (a normal response, not a fault); otherwise `APPROVED`. `transactionId` = `TX-<uuid>`. Every transaction is stored.
- **Idempotent by orderId**: the same orderId sent again returns the stored transaction, never a second charge.
- **VerifyPayment**: returns the stored transaction for a transactionId.
- **SOAP Faults** (faultcode `SOAP-ENV:Client`, faultstring = `CODE: message`):
  `INVALID_AMOUNT` (amount <= 0), `INVALID_REQUEST` (blank customerId, currency not 3 letters, or a message that does
  not match the XSD), `TRANSACTION_NOT_FOUND` (unknown transactionId).
- `PAYMENT_SIMULATED_DELAY_MS` > 0 makes ProcessPayment sleep, to demo timeouts.

## Configuration (environment variables)

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8083` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/paymentdb` | JDBC URL of the payment database |
| `DB_USER` | none (required) | Database user |
| `DB_PASSWORD` | none (required) | Database password |
| `PAYMENT_MAX_AMOUNT` | `500` | Amounts above this are rejected |
| `PAYMENT_SIMULATED_DELAY_MS` | `0` | Artificial delay inside ProcessPayment |

## Build and test

```bash
mvn test          # generates the JAXB classes, runs unit + SOAP integration tests on H2 (no PostgreSQL needed)
mvn package       # builds target/payment-service-1.0.0.jar
```

## Run locally

```bash
# PostgreSQL in Docker (example values, not real secrets)
docker run -d --name payment-db -p 5434:5432 -e POSTGRES_DB=paymentdb \
  -e POSTGRES_USER=sr -e POSTGRES_PASSWORD=local_only_pw postgres:16-alpine

DB_URL=jdbc:postgresql://localhost:5434/paymentdb DB_USER=sr DB_PASSWORD=local_only_pw mvn spring-boot:run
```

## Example calls (sample requests in `requests/`)

```bash
curl http://localhost:8083/ws/payment.wsdl

curl -X POST http://localhost:8083/ws -H "Content-Type: text/xml; charset=utf-8" \
     --data-binary @requests/process-payment.xml                  # APPROVED

curl -X POST http://localhost:8083/ws -H "Content-Type: text/xml; charset=utf-8" \
     --data-binary @requests/process-payment-rejected.xml         # REJECTED (600 > 500)

curl -X POST http://localhost:8083/ws -H "Content-Type: text/xml; charset=utf-8" \
     --data-binary @requests/process-payment-invalid-amount.xml   # SOAP Fault INVALID_AMOUNT (HTTP 500)

# Put the transactionId returned above into requests/verify-payment.xml, then:
curl -X POST http://localhost:8083/ws -H "Content-Type: text/xml; charset=utf-8" \
     --data-binary @requests/verify-payment.xml
```

On Windows PowerShell, type `curl.exe` instead of `curl`.

## Docker

```bash
docker build -t payment-service ./payment-service
docker run --rm -p 8083:8083 -e DB_URL=jdbc:postgresql://payment-db:5432/paymentdb \
  -e DB_USER=sr -e DB_PASSWORD=local_only_pw --network <network> payment-service
```
