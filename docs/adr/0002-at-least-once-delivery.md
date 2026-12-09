# ADR-0002 — At-least-once delivery, signed and replayable

**Status:** Accepted

## Context

A relay cannot promise exactly-once delivery over HTTP. The receiver may process
a request and fail before responding; the relay then retries and the receiver
sees the event twice. Pretending otherwise produces systems that silently lose
data or double-charge customers.

## Decision

Deliver **at least once**, make duplicates detectable, and make replay explicit.

1. Every event gets a stable `X-Webhook-Id` at ingest. The same id is reused for
   every retry and every replay, so a receiver can deduplicate on it.
2. Each attempt sends:
   - `X-Webhook-Id` — stable event identity
   - `X-Webhook-Attempt` — attempt number within the current run
   - `X-Webhook-Timestamp` — epoch seconds
   - `X-Webhook-Signature: sha256=<hex>` — HMAC-SHA256 over `"{timestamp}.{body}"`
3. A `2xx` marks the event `DELIVERED`. Anything else schedules a retry with
   exponential backoff until `maxAttempts`, then marks it `DEAD`.
4. Replay resets the run (attempt count and next attempt) but keeps the full
   attempt history. Attempt numbers continue across replays so the timeline is
   not rewritten.
5. Receivers are expected to reject stale timestamps (for example, older than
   five minutes) and to compare signatures in constant time.

## Why sign `timestamp.body`

Signing only the body lets an attacker replay a captured request forever. Binding
the timestamp into the signature makes old requests verifiable but rejectable by
freshness policy. This is the same shape Stripe and GitHub use.

## Why not exactly-once

It would require the receiver to participate in a transaction with the relay —
a distributed commit over an untrusted third party. At-least-once plus a stable
idempotency key is the honest contract, and it is what every mature webhook
provider ships.

## Consequences

- A receiver that ignores `X-Webhook-Id` may process duplicates. That is a
  documented contract, not a bug.
- Replays intentionally create additional attempts; the UI shows them as part of
  one event timeline rather than hiding earlier failures.
- Delivery is not ordered. Two events for the same endpoint may be in flight at
  once; receivers that need ordering must key on their own sequence.
