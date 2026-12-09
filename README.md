# webhook-relay

[![CI](https://github.com/soumikseth/webhook-relay/actions/workflows/ci.yml/badge.svg)](https://github.com/soumikseth/webhook-relay/actions/workflows/ci.yml)

A webhook inspector and **reliable relay**: receive any JSON webhook, inspect the
exact headers and body, forward it to your target with **HMAC signatures**,
**exponential-backoff retries**, a **dead-letter queue**, and one-click **replays**.

Built with Java 21 · Spring Boot 3.5 · PostgreSQL · Flyway. No queue broker to
operate: the delivery queue lives in PostgreSQL and is claimed with a portable
compare-and-set, so you can run several app instances safely.

```
sender ──POST /in/:slug──▶ ingest ──▶ PostgreSQL (PENDING)
                                         │
                              worker ────┘  claim → POST + HMAC → target
                                 │                 2xx  → DELIVERED
                                 └── failure → RETRYING (backoff) → DEAD
                                                    │
                                          dashboard: replay
```

## Why this exists

Webhooks fail in boring, expensive ways: a target is briefly down, a response is
slow, a payload is malformed, and the event silently disappears. Most "webhook
test" tools stop at capture. This one treats delivery as a durable state machine:
every attempt is recorded, retries are scheduled, exhausted events land in a
dead-letter state, and replay is an explicit action rather than a hope.

## Features

- **Capture** any method, content type and headers at `POST /in/{slug}` and return
  `202 Accepted` immediately.
- **Reliable delivery** with exponential backoff (default 2s → 5min cap) and a
  configurable max attempt count per endpoint.
- **Dead-letter queue** — exhausted events stay visible and replayable instead of
  vanishing.
- **HMAC-SHA256 signatures** over `{timestamp}.{body}` with
  `X-Webhook-Timestamp` and `X-Webhook-Signature: sha256=...`.
- **Idempotency** — the stable `X-Webhook-Id` header is preserved across retries
  and replays.
- **Crash recovery** — deliveries stuck in `DELIVERING` are reclaimed after a
  configurable timeout.
- **Built-in dashboard** — stats, endpoint management, event detail with payload,
  headers and every attempt, plus replay.
- **Portable** — PostgreSQL in production, in-memory H2 (PostgreSQL mode) for
  local runs and tests.

## Quick start

### Docker Compose (PostgreSQL)

```bash
docker compose up --build
open http://localhost:8080
```

The default admin token is `dev-token`; set `ADMIN_TOKEN` to change it.

### Local, without Docker

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=h2
```

H2 runs in PostgreSQL compatibility mode, so the same Flyway migration applies.
Dashboard: http://localhost:8080.

## Try it

Create an endpoint (mutations need the admin token):

```bash
curl -s -X POST localhost:8080/api/endpoints \
  -H 'Content-Type: application/json' \
  -H 'X-Admin-Token: dev-token' \
  -d '{
        "name": "My receiver",
        "slug": "demo",
        "targetUrl": "https://webhook.site/your-unique-url",
        "secret": "whsec_demo",
        "maxAttempts": 6
      }'
```

Send an event:

```bash
curl -i -X POST localhost:8080/in/demo \
  -H 'Content-Type: application/json' \
  -d '{"event":"order.created","id":42}'
```

The relay captures it and forwards it to your target. The dashboard shows the
status, every attempt, and the response body.

### Verify a signature (Node)

```js
import crypto from "node:crypto";

const expected = "sha256=" + crypto
  .createHmac("sha256", secret)
  .update(`${timestamp}.${rawBody}`)
  .digest("hex");

// compare in constant time
crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(received));
```

## API

Read-only endpoints are public; anything that mutates state requires
`X-Admin-Token`.

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `POST/PUT/PATCH` | `/in/{slug}` | public | Capture an event (202 + event id) |
| `GET` | `/api/stats` | public | Counts by status |
| `GET` | `/api/endpoints` | public | List endpoints (secrets never returned) |
| `POST` | `/api/endpoints` | token | Create an endpoint |
| `DELETE` | `/api/endpoints/{id}` | token | Delete an endpoint and its events |
| `GET` | `/api/events?endpointId=&status=&limit=` | public | List events |
| `GET` | `/api/events/{id}` | public | Event with headers, body, attempts |
| `POST` | `/api/events/{id}/replay` | token | Requeue an event |
| `GET` | `/health` | public | Liveness |

## Configuration

| Variable | Default | Notes |
| --- | --- | --- |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/relay` | JDBC URL |
| `DATABASE_USER` / `DATABASE_PASSWORD` | `relay` / `relay` | |
| `ADMIN_TOKEN` | `dev-token` | **Change in any real deployment** |
| `PORT` | `8080` | |
| `MAX_BODY_BYTES` | `1048576` | Ingest body limit |
| `DELIVERY_TIMEOUT_SECONDS` | `10` | Per-attempt HTTP timeout |
| `BACKOFF_BASE_SECONDS` | `2` | First retry delay |
| `BACKOFF_MAX_SECONDS` | `300` | Delay cap |
| `WORKER_ENABLED` | `true` | Disable to run API-only instances |

## Tests

```bash
mvn verify
```

Eight tests: HMAC known-answer vector, backoff policy, and an end-to-end flow
against H2 that covers signing, successful delivery, retries into the
dead-letter state, replay, paused endpoints and unknown slugs. CI additionally
runs the packaged app against a real PostgreSQL service and asserts a delivery
reaches `DELIVERED`.

## Design notes

- [ADR-0001](docs/adr/0001-db-backed-queue.md) — why the queue is a table, not Kafka.
- [ADR-0002](docs/adr/0002-at-least-once-delivery.md) — at-least-once semantics,
  signatures and replay.

## Security notes

- **Read vs write split**: the dashboard is read-only without a token; mutations
  require `X-Admin-Token`, compared in constant time.
- **Untrusted payloads**: the dashboard renders everything with `textContent`,
  never `innerHTML`, so a malicious webhook cannot inject markup or scripts.
- **Captured headers may contain secrets** (`authorization`, `cookie`). Treat the
  event store as sensitive and set a retention policy.
- **SSRF**: an admin can point a target at an internal address. Run this behind
  trusted administration, or add a target allowlist before exposing it publicly.
- **Secrets at rest**: signing secrets are stored as-is (they must be replayed to
  compute HMAC). Use disk/column encryption or a secrets manager in production.
- **Body limit** is enforced before the payload is processed.

## Known limitations

- Read-only API has no authentication — intended for a single-operator demo.
- No pagination beyond `limit=200`, no retention job, no per-endpoint rate limit.
- One relay hop; no fan-out or transformations (yet).
