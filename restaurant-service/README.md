# Restaurant Service (REST)

Manages restaurants, their menus and dishes for Smart Restaurant. It exposes a versioned **REST/JSON** API
(`/api/v1`). The Order Service calls `GET /api/v1/dishes/{id}` to check that a dish exists, is available, and to read
its price.

| Item | Value |
|---|---|
| Base URL | `http://localhost:8081/api/v1` (in Docker: `http://restaurant-service:8081/api/v1`) |
| Swagger UI | `http://localhost:8081/swagger-ui.html` |
| OpenAPI | `http://localhost:8081/v3/api-docs` (YAML copy in `contracts/openapi/restaurant-v1.yaml`) |
| Health | `GET http://localhost:8081/actuator/health` |

## Endpoints

| Method | URI | Success | Errors |
|---|---|---|---|
| GET | `/api/v1/restaurants?cuisineType=` | 200 list | |
| GET | `/api/v1/restaurants/{id}` | 200 | 404 |
| POST | `/api/v1/restaurants` | 201 + `Location` | 400 |
| PUT | `/api/v1/restaurants/{id}` | 200 | 400, 404 |
| DELETE | `/api/v1/restaurants/{id}` (also deletes its dishes) | 204 | 404 |
| GET | `/api/v1/restaurants/{restaurantId}/dishes?available=` | 200 list | 404 |
| POST | `/api/v1/restaurants/{restaurantId}/dishes` | 201 + `Location: /api/v1/dishes/{id}` | 400, 404 |
| GET | `/api/v1/dishes/{id}` | 200 | 404 |
| PUT | `/api/v1/dishes/{id}` | 200 | 400, 404 |
| DELETE | `/api/v1/dishes/{id}` | 204 | 404 |
| PATCH | `/api/v1/dishes/{id}/availability` body `{"available": false}` | 200 | 400, 404 |

Dish JSON (read by the Order Service):

```json
{ "id": 1, "restaurantId": 1, "name": "Margherita", "description": "Tomato, mozzarella, basil",
  "price": 12.50, "available": true, "category": "MAIN" }
```

Every error uses the same JSON shape (produced by one `@RestControllerAdvice`):

```json
{ "timestamp": "2026-12-07T13:52:24Z", "status": 400, "error": "Bad Request", "message": "Validation failed",
  "path": "/api/v1/restaurants/1/dishes",
  "fieldErrors": [ { "field": "price", "message": "must be greater than or equal to 0.01" } ] }
```

Validation: restaurant `name` required (2-100 chars), `address` required; dish `name` required, `price` >= 0.01,
`category` one of `STARTER`, `MAIN`, `DESSERT`, `DRINK`. All prices are in TND.

Seed data (inserted at startup when the tables are empty): 3 restaurants and dishes **1 to 12**; dish 4 (Cola) is
unavailable. The Order Service and the demo rely on these ids.

## Configuration (environment variables)

| Variable | Default | Description |
|---|---|---|
| `SERVER_PORT` | `8081` | HTTP port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/restaurantdb` | JDBC URL of the restaurant database |
| `DB_USER` | none (required) | Database user |
| `DB_PASSWORD` | none (required) | Database password |

## Build and test

```bash
mvn test       # 22 tests: service unit tests (Mockito) + REST integration test (MockMvc) on H2, no PostgreSQL needed
mvn package    # builds target/restaurant-service-1.0.0.jar
```

## Run locally

```bash
# PostgreSQL in Docker (example values, not real secrets)
docker run -d --name restaurant-db -p 5433:5432 -e POSTGRES_DB=restaurantdb \
  -e POSTGRES_USER=sr -e POSTGRES_PASSWORD=local_only_pw postgres:16-alpine

DB_URL=jdbc:postgresql://localhost:5433/restaurantdb DB_USER=sr DB_PASSWORD=local_only_pw mvn spring-boot:run
```

On Windows PowerShell, set the variables first: `$env:DB_URL = "..."`, `$env:DB_USER = "sr"`, `$env:DB_PASSWORD = "..."`.

## Example calls

```bash
curl http://localhost:8081/actuator/health
curl http://localhost:8081/api/v1/restaurants
curl http://localhost:8081/api/v1/restaurants/1/dishes?available=true
curl http://localhost:8081/api/v1/dishes/1
curl -i http://localhost:8081/api/v1/dishes/999                       # 404 + error JSON

curl -i -X POST http://localhost:8081/api/v1/restaurants -H "Content-Type: application/json" \
     -d '{"name":"Le Golfe","address":"Port El Kantaoui, Sousse","cuisineType":"Seafood"}'   # 201 + Location

curl -i -X POST http://localhost:8081/api/v1/restaurants/1/dishes -H "Content-Type: application/json" \
     -d '{"name":"Free Pizza","price":0,"category":"MAIN"}'                                    # 400 + fieldErrors

curl -X PATCH http://localhost:8081/api/v1/dishes/2/availability -H "Content-Type: application/json" \
     -d '{"available":false}'
```

On Windows PowerShell, type `curl.exe` instead of `curl`. The full set of calls, with success and error cases, is in
the Postman collection `postman/smart-restaurant-sajed.postman_collection.json`.

## Docker

```bash
docker build -t restaurant-service ./restaurant-service
docker run --rm -p 8081:8081 -e DB_URL=jdbc:postgresql://restaurant-db:5432/restaurantdb \
  -e DB_USER=sr -e DB_PASSWORD=local_only_pw --network <network> restaurant-service
```

The image is multi-stage: Maven builds the jar in a first image that is thrown away, and only a small JRE plus the jar
are kept, running as a non-root user.
