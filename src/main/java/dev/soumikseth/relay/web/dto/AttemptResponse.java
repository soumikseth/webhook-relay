package dev.soumikseth.relay.web.dto;

import java.time.Instant;

public record AttemptResponse(
        int attemptNo,
        Integer statusCode,
        String error,
        String responseBody,
        long durationMs,
        Instant attemptedAt
) {
}
