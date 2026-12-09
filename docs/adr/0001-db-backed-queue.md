# ADR-0001 — Delivery queue is a PostgreSQL table, not Kafka or Redis

**Status:** Accepted

## Context

The relay must schedule a retry at a future time, survive restarts, and be safe
to run on more than one instance. The obvious options are a message broker
(Kafka, RabbitMQ), a Redis-backed queue, a cloud queue (SQS), or a table in the
database that already stores events.

## Decision

Events *are* the queue. An event row carries its status, attempt count and
`next_attempt_at`. A scheduled worker polls for due rows and claims each one with
a compare-and-set update:

```sql
UPDATE event
SET status = 'DELIVERING', claimed_by = ?, claimed_at = ?
WHERE id = ?
  AND status IN ('PENDING', 'RETRYING')
  AND next_attempt_at <= ?
```

Claiming is optimistic, not a `SELECT ... FOR UPDATE SKIP LOCKED`: the same
query is valid on PostgreSQL and on H2, and a lost race simply returns 0, so a
second worker moves on.

## Why

- **One datastore.** Ingest is a single transaction — the event is durable before
  the sender gets `202`. With a broker, the write and the publish must be tied
  together (outbox pattern) to avoid losing or duplicating events.
- **Operational simplicity.** `docker compose up` is the whole deployment. A
  portfolio service should not require a broker, a schema registry and three
  health checks to demo.
- **The state machine is visible.** Retry counts, next attempt, last error and
  dead-letter status are columns you can query and show in the UI.
- **Portable.** The same migration runs on PostgreSQL and H2 in PostgreSQL mode,
  which keeps the test suite honest without Docker.

## Trade-offs

- Polling adds latency (default 2s). That is invisible for webhooks and tunable
  with `relay.worker.interval-ms`.
- The queue shares a database with reads and writes. At high throughput this
  becomes the bottleneck; the escape hatch is to keep the event table as the
  source of truth and publish an outbox row to a broker.
- `SKIP LOCKED` would avoid even the small claim contention. It is deliberately
  traded for portability here; the CAS remains correct under concurrency.

## Alternatives considered

- **Kafka** — excellent for fan-out and replay, but heavy for a single relay hop
  and needs an outbox to make ingest atomic.
- **Redis streams** — fast and simple, but introduces a second stateful system
  whose durability story is weaker than PostgreSQL's.
- **SQS** — solid, but cloud-specific and makes local development depend on
  credentials.
