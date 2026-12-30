# Order API

A small REST API for managing orders, built with Java 17, Spring Boot 4 and PostgreSQL for the Code To Couture backend assignment.

- **Part 1:** this API, with both bonuses (idempotency and rate limiting)
- **Part 2:** [System design: receiving Shopify webhooks](docs/SYSTEM_DESIGN.md), with a diagram

**Live API:** https://ctc-order-api-zoue.onrender.com

## Try it

Every `/api` request needs the header `X-API-Key`. The key for the live API is in my submission email, not in this repository.

- **In the browser:** open the live URL. It shows the Swagger page: click **Authorize**, enter the key and try each endpoint.
- **In Postman:** import [`postman/order-api.postman_collection.json`](postman/order-api.postman_collection.json), set `apiKey`, and run the requests from top to bottom. Each one has a saved example of the real answer from the live API.
- **In a terminal:** `BASE_URL=https://ctc-order-api-zoue.onrender.com API_KEY=<key> scripts/smoke-test.sh`

The live API runs on a free plan that sleeps when nobody uses it, so the first request can take about a minute.

## Run it on your computer

**With Docker** (the same setup as production, with real Postgres):

```bash
docker compose up --build
```

Open http://localhost:8090. The local API key is `local-dev-key-123`.

**With only Java 17** (an in-memory database, empty again after each restart):

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Open http://localhost:8080. On Windows, use `mvnw.cmd`.

**Tests:**

```bash
./mvnw test
```

There are 50 tests. Unit tests cover the order rules and the rate limiter. API tests send real HTTP-style requests through the whole app to a database, including 8 clients using one idempotency key at the same moment.

## Endpoints

| Method and path | What it does | Success |
| --- | --- | --- |
| `POST /api/orders` | Create an order | `201` |
| `GET /api/orders/{id}` | Read one order | `200` |
| `GET /api/orders?status=paid&page=0&size=20` | List orders, newest first | `200` |
| `PUT /api/orders/{id}` | Replace the customer and items of a pending order | `200` |
| `PATCH /api/orders/{id}/status` | Mark as `paid` or `shipped` | `200` |
| `POST /api/orders/{id}/cancel` | Cancel an order | `200` |
| `GET /actuator/health` | Health check, no key needed | `200` |

```bash
curl -X POST http://localhost:8090/api/orders \
  -H 'X-API-Key: local-dev-key-123' \
  -H 'Idempotency-Key: my-first-order' \
  -H 'Content-Type: application/json' \
  -d '{"customer": {"name": "Asha Rao", "email": "asha@example.com"},
       "items": [{"product": "Silk scarf", "quantity": 2, "price": 499.50}]}'
```

**Status rules:**

```
pending ──> paid ──> shipped
   └──────────┴────> cancelled
```

**Errors** all use one format ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)), and `400` names each wrong field:

| Code | Meaning |
| --- | --- |
| `400` | The request is not valid |
| `401` | The API key is missing or wrong |
| `404` | No such order |
| `409` | Not allowed in the order's current status, or someone else changed it at the same time |
| `422` | The idempotency key was already used for a different order |
| `429` | Too many write requests; `Retry-After` says how many seconds to wait |

## Design choices

**Structure.** Controller, then service, then repository. The rules about an order (what can change and when) are inside the `Order` class, so no code can skip them.

**The total is always calculated by the server.** A request that tries to send a `total` or `status` is refused. Money is `BigDecimal` and `numeric`, never `double`.

**The API key protects reading too.** The brief asks for write operations only, but orders contain names and email addresses, and this API is on the public internet.

**Cancelling keeps the order.** It becomes `cancelled` instead of being deleted, because a shop needs its history.

**The database protects the data as well.** Flyway creates the tables, and the database has its own checks. A version number on each order stops two people from overwriting each other's changes.

### Bonus: idempotency

If a client sends an order and the connection drops, it does not know whether the order was created. It can safely send the same request again with the same `Idempotency-Key`:

- **Same key, same order:** returns the first order with `200` and `Idempotency-Replayed: true`. Nothing new is created.
- **Same key, different order:** `422`, because that is almost certainly a mistake in the client.

The key is stored on the order with a **unique constraint**. Looking first and then inserting is not enough: two requests at the same moment could both find nothing. With the constraint, the database lets only one in, and the other request then returns the winner's order.

### Bonus: rate limiting

Each instance allows 30 write requests per minute, then answers `429` with `Retry-After`. Reading is not limited. The key is checked first, so strangers cannot use up the limit.

I sent 60 write requests to the live API, 10 at a time. The limiter let 30 through and refused the other 30: [full output](docs/load-test-live.txt).

To run it yourself: `BASE_URL=https://ctc-order-api-zoue.onrender.com API_KEY=<key> scripts/load-test.sh`

## Trade-offs under time pressure

- **One API key for everyone.** Simple, but it cannot say who did what. With several clients I would store a hashed key for each, or use JWT for users.
- **The rate limit is in memory.** With two running copies the real limit doubles; I would move the counter to Redis. A fixed window also allows a short burst where two windows meet.
- **Idempotency keys never expire.** I would clear them after a day or so.
- **Tests use H2 in PostgreSQL mode,** so `./mvnw test` needs nothing installed. I also ran the same tests against real Postgres 17. In a team I would do that automatically with Testcontainers.
- **One currency.** Prices have no currency field.
- **Anyone with the key can mark an order as paid.** In a real shop, that would come from the payment provider.
