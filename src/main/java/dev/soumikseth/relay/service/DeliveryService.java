package dev.soumikseth.relay.service;

import dev.soumikseth.relay.domain.DeliveryAttempt;
import dev.soumikseth.relay.domain.Endpoint;
import dev.soumikseth.relay.domain.Event;
import dev.soumikseth.relay.domain.EventStatus;
import dev.soumikseth.relay.repo.DeliveryAttemptRepository;
import dev.soumikseth.relay.repo.EventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Performs one delivery attempt and records the outcome. Deliberately not
 * transactional around the HTTP call: holding a database connection for a
 * remote timeout is how pools die. Each repository call has its own short
 * transaction.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final EventRepository events;
    private final DeliveryAttemptRepository attempts;
    private final HttpClient httpClient;
    private final HmacSigner signer;
    private final BackoffPolicy backoff;
    private final long timeoutSeconds;
    private final int maxResponseBytes;

    public DeliveryService(EventRepository events,
                           DeliveryAttemptRepository attempts,
                           HttpClient httpClient,
                           HmacSigner signer,
                           BackoffPolicy backoff,
                           @Value("${relay.delivery.timeout-seconds:10}") long timeoutSeconds,
                           @Value("${relay.delivery.max-response-bytes:2048}") int maxResponseBytes) {
        this.events = events;
        this.attempts = attempts;
        this.httpClient = httpClient;
        this.signer = signer;
        this.backoff = backoff;
        this.timeoutSeconds = timeoutSeconds;
        this.maxResponseBytes = maxResponseBytes;
    }

    public void deliver(UUID eventId) {
        Optional<Event> maybeEvent = events.findWithEndpoint(eventId);
        if (maybeEvent.isEmpty()) {
            return;
        }
        Event event = maybeEvent.get();
        Endpoint endpoint = event.getEndpoint();
        int runAttempt = event.getAttemptCount() + 1;
        // Attempt numbers keep counting across replays so the history reads as
        // one timeline; runAttempt still governs the per-run retry limit.
        int sequence = (int) attempts.countByEventId(eventId) + 1;
        String body = event.getBody() == null ? "" : event.getBody();

        Instant startedAt = Instant.now();
        long startedNanos = System.nanoTime();
        Integer statusCode = null;
        String responseBody = null;
        String error = null;
        boolean delivered = false;

        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint.getTargetUrl()))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", Optional.ofNullable(event.getContentType()).orElse("application/json"))
                    .header("X-Webhook-Id", event.getId().toString())
                    .header("X-Webhook-Attempt", Integer.toString(runAttempt))
                    .header("User-Agent", "webhook-relay/0.1")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));

            if (endpoint.getSecret() != null && !endpoint.getSecret().isBlank()) {
                long timestamp = startedAt.getEpochSecond();
                builder.header("X-Webhook-Timestamp", Long.toString(timestamp));
                builder.header("X-Webhook-Signature", signer.sign(endpoint.getSecret(), timestamp + "." + body));
            }

            HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            statusCode = response.statusCode();
            responseBody = truncate(response.body(), maxResponseBytes);
            delivered = statusCode >= 200 && statusCode < 300;
            if (!delivered) {
                error = "HTTP " + statusCode;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            error = "Interrupted while delivering";
        } catch (Exception e) {
            error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }

        long durationMs = Math.max(0, (System.nanoTime() - startedNanos) / 1_000_000);
        attempts.save(new DeliveryAttempt(eventId, sequence, statusCode, error, responseBody, durationMs, Instant.now()));

        if (delivered) {
            events.finishDelivered(eventId, runAttempt, Instant.now(), EventStatus.DELIVERED);
        } else {
            boolean dead = runAttempt >= event.getMaxAttempts();
            Instant nextAttempt = dead ? null : Instant.now().plus(backoff.delayAfterFailure(runAttempt));
            events.finishFailed(eventId, dead ? EventStatus.DEAD : EventStatus.RETRYING,
                    runAttempt, nextAttempt, error);
        }

        log.info("delivery event={} attempt={}/{} seq={} httpStatus={} delivered={}",
                eventId, runAttempt, event.getMaxAttempts(), sequence, statusCode, delivered);
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max) + "...";
    }
}
