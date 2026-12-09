package dev.soumikseth.relay.web.dto;

import dev.soumikseth.relay.domain.EventStatus;

import java.time.Instant;
import java.util.UUID;

public record EventSummary(
        UUID id,
        UUID endpointId,
        String endpointSlug,
        String endpointName,
        String method,
        EventStatus status,
        int attemptCount,
        int maxAttempts,
        Instant receivedAt,
        Instant nextAttemptAt,
        Instant deliveredAt,
        String lastError
) {
}
