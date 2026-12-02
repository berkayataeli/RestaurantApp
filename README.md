# RestaurantApp
RESTful backend for many restaurants: per-restaurant daily menus, placing orders, and tracking order status.

## Quick start: one command

Builds the project, runs all tests, starts the application in the background (local profile, no
external services), then runs a demo that logs in as customers and restaurants, places an idempotent
order, walks it through the status flow, changes a menu price, and fires two concurrent updates. It
ends by printing the orders and the outbox events from the application log.

```bash
./run.sh            # Linux / macOS / Git Bash
run                 # Windows (cmd or PowerShell: .\run.cmd)
```

| Option | Linux / macOS | Windows |
|---|---|---|
| Skip the tests | `./run.sh --skip-tests` | `run --skip-tests` |
| Stop the application | `./run.sh stop` | `run stop` |
| Use another port | `PORT=9090 ./run.sh` | `run -Port 9090` |
| Demo against a running app | `./demo.sh` | `demo` |

The application keeps running after the script; logs are in `target/app-<port>.log`. To try requests by
hand, open [`requests.http`](requests.http) in IntelliJ IDEA / VS Code (REST Client).

## Running

Requires **Java 21** (virtual threads). Nothing else locally: the Maven Wrapper downloads Maven.

| Profile | Database | Cache | Events |
|---|---|---|---|
| default (local) | in-memory H2 + dev seed data | in-process | logged, not sent |
| `prod` | PostgreSQL | Redis | Kafka (`order-events` topic) |

```bash
./mvnw spring-boot:run                                   # local
SPRING_PROFILES_ACTIVE=prod DB_URL=... REDIS_HOST=... KAFKA_BOOTSTRAP_SERVERS=... JWT_SECRET=... java -jar target/RestaurantApp-*.jar
```

Swagger UI: `/swagger-ui.html` · Health: `/actuator/health` · H2 console (local): `/h2-console`

The schema is managed by Flyway (`src/main/resources/db/migration`); Hibernate only validates it.

## Authentication

`POST /api/auth/login` with `{"username":"john","password":"password123"}` returns a JWT; send it as
`Authorization: Bearer <token>`. The token carries the role and the customer / restaurant the user acts for,
so callers never pass their own identity in requests.

Local accounts (password `password123` for all):

| User | Role | Acts for |
|---|---|---|
| `john`, `jane` | CUSTOMER | customer 1, customer 2 |
| `roma`, `grill` | RESTAURANT | restaurant 1 (Trattoria Roma), restaurant 2 (Anatolian Grill) |
| `admin` | ADMIN | everything |

## API

| Method | Path | Who | Notes |
|---|---|---|---|
| POST | `/api/auth/login` | anyone | Returns `accessToken` (1 h). |
| GET | `/api/restaurants/{id}/menus/{day}` | anyone | Day is case-insensitive. Cached (Redis + `Cache-Control: max-age=60`). |
| PUT | `/api/restaurants/{id}/menus/{day}` | own restaurant, admin | `{"foodIds":[1,2]}` replaces the day's menu (creates it if missing). |
| DELETE | `/api/restaurants/{id}/menus/{day}` | own restaurant, admin | |
| POST | `/api/restaurants/{id}/foods` | own restaurant, admin | `{"name","type","description","price"}` → `201` |
| PATCH | `/api/restaurants/{id}/foods/{foodId}` | own restaurant, admin | Partial update (`price`, `active`, ...). |
| POST | `/api/orders` | customer | `{"restaurantId":1,"items":[{"foodId":1,"quantity":2}]}` → `201`. Optional `Idempotency-Key` header. |
| GET | `/api/orders/{orderId}` | owner customer, the restaurant, admin | Restaurants/admins also get `customerOrderCount` and kitchen `priority`. |
| GET | `/api/orders?status=&page=&size=` | everyone, scoped | Customers see their orders, restaurants theirs; admins pass `restaurantId` or `customerId`. `size` ≤ 100. |
| PATCH | `/api/orders/{orderId}/status` | the restaurant, admin; customer: cancel only | `{"status":"DELIVERING"}` → `204`. |

Status flow: `PREPARING → DELIVERING → DELIVERED`, and `PREPARING`/`DELIVERING → CANCELLED`.
A customer may cancel their own order only while it is `PREPARING`.

Errors use RFC 9457 problem JSON: `400` validation, `401` not logged in, `403` not allowed, `404` not found
(also for other people's orders, so their existence is not revealed), `409` illegal transition or concurrent
update, `422` unavailable food / reused idempotency key.

### Idempotent ordering

Send a unique `Idempotency-Key` (8–64 chars, `[A-Za-z0-9_-]`) with `POST /api/orders`. Retrying with the
same key returns the original order with `200` and `Idempotent-Replayed: true` instead of creating a
duplicate, even when retries arrive concurrently. The same key with a different request body is `422`.

### Menu cache

Menus are cached per restaurant and day. Menu and food changes evict exactly the affected entries
after the transaction commits, so changes are visible immediately (browsers / CDNs may keep a response
for up to 60 s because of `Cache-Control`). The 10 min TTL is only a safety net.

## Events

Order changes write an `OrderEvent` to the `outbox_event` table in the same transaction. A background relay
publishes them to Kafka, keyed by `restaurantId` (per-restaurant ordering), with an `eventId` header.
Delivery is at-least-once: consumers must de-duplicate on `eventId`.
