package dev.soumikseth.relay.web.dto;

import java.time.Instant;
import java.util.UUID;

public record EndpointResponse(
        UUID id,
        String slug,
        String name,
        String targetUrl,
        boolean active,
        boolean hasSecret,
        int maxAttempts,
        Instant createdAt
) {
}
