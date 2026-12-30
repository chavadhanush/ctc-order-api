# Part 2: Receiving Shopify webhooks reliably

**The idea in one sentence:** save the event first, tell Shopify "got it" straight away, and do the real work afterwards, where it can be retried safely.

![Architecture diagram](webhook-architecture.png)

## The path of one event

1. A customer places an order. Shopify sends an `orders/create` webhook to the **receiver**.
2. The receiver checks the signature, saves the event in the `webhook_events` table and answers `200`. It does nothing else.
3. A **worker** picks up the event, does the work (for example, tells the stock system) and marks it `DONE`.
4. If the stock system is down, the worker sets a later time for the next attempt. Nothing is lost, because the event is still in the table.

## 1. Receiving and storing events

Shopify waits **5 seconds** for an answer and counts anything outside the 200 range as a failure. So the receiver must be quick and must not depend on other services.

- **Check the signature.** Shopify signs the body and sends the result in `X-Shopify-Hmac-Sha256`. The receiver computes the same HMAC-SHA256 with our app secret over the **raw** body, before parsing the JSON, and compares the two in constant time. A wrong signature gets `401`.
- **Save, then answer.** The `200` is sent only after the database commit. If the save fails, we answer `500` and Shopify sends the event again.

```sql
CREATE TABLE webhook_events (
    webhook_id      varchar(100) PRIMARY KEY,   -- X-Shopify-Webhook-Id
    topic           varchar(100) NOT NULL,
    shop            varchar(255) NOT NULL,
    triggered_at    timestamptz  NOT NULL,
    payload         jsonb        NOT NULL,
    status          varchar(20)  NOT NULL,      -- PENDING, PROCESSING, DONE, FAILED
    attempts        integer      NOT NULL DEFAULT 0,
    next_attempt_at timestamptz  NOT NULL,
    last_error      text
);
```

**Why a Postgres table and not RabbitMQ or SQS?** For a normal store, Postgres is fast enough, we already run it, and every event can be looked up with plain SQL. Workers take rows with `FOR UPDATE SKIP LOCKED`, so two workers never take the same event. I would move to a real queue when many teams need the same events or the volume is more than one database can handle.

## 2. Retrying when processing fails

- **Temporary problems** (timeout, `500`, `429`): try again after 30 seconds, then 1 minute, 2, 4 and so on, up to 1 hour between tries. A little random time is added, so that all events do not come back at the same second when the service recovers.
- **After 10 attempts** (about 3 hours): the event becomes `FAILED` and someone is alerted. It stays in the table, and after the problem is fixed it can be replayed by setting it back to `PENDING`.
- **Permanent problems** (for example, the service says the data is invalid): straight to `FAILED`. Trying again would give the same answer.
- **The worker crashes halfway:** when a worker takes an event it marks it `PROCESSING` with a time limit. If the limit passes, another worker takes the event.

**What if our receiver is the one that is down?** Shopify retries 8 times over 4 hours. If all of them fail, a subscription created through the Admin API is deleted. That is why there is also a **reconciliation job**: every hour it asks the Shopify Admin API which orders and products changed and adds anything we missed. Shopify recommends this too.

## 3. Not processing the same event twice

Shopify can send the same event more than once, for example when our `200` was lost on the way. There are two protections, because there are two places where a repeat can happen.

1. **At the door.** `X-Shopify-Webhook-Id` is the same for every retry of a delivery, and it is the primary key of the table. A second insert does nothing (`ON CONFLICT DO NOTHING`), and we still answer `200`.
2. **At the downstream service.** The worker could finish the call and crash before it writes `DONE`. The event would then run again. So the worker sends the webhook id as an **idempotency key**, and the other service ignores a repeat. This is the same technique as `Idempotency-Key` in Part 1.

**Events can also arrive in the wrong order.** Shopify does not promise an order. For product updates, we compare the `updated_at` in the payload with the one we have saved and skip the event if it is older.

## 4. What I would monitor

| What | Alert when | What it tells us |
| --- | --- | --- |
| **Age of the oldest waiting event** | over 10 minutes | The most useful one: workers are stuck or too slow |
| Number of `FAILED` events | more than 0 | A person has to look |
| Receiver response time | slowest 5% over 2 seconds | We are getting close to Shopify's 5-second limit |
| Receiver errors (`5xx`) | over 1% | Shopify is retrying, and may delete the subscription |
| Wrong signatures | sudden increase | The secret changed, or someone is sending fake events |
| No events at all | longer than is normal for the store | The subscription may be gone. Silence looks healthy on every other chart |
| Events only reconciliation found | more than 0 | Webhooks are being lost somewhere |

Each log line carries the webhook id, so one event can be followed from arrival to `DONE`.

## Trade-offs

- **The work is not instant.** It usually happens within seconds, not inside the webhook call. In return, a slow service can never make us miss an event.
- **Every event is processed at least once, not exactly once.** Exactly once is not possible across two systems, so the work has to be safe to repeat.
- **The table grows.** `DONE` events are deleted after 30 days.

*Shopify limits and headers are from the [Shopify webhook documentation](https://shopify.dev/docs/apps/build/webhooks), read in December 2026.*
