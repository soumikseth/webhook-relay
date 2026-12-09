package dev.soumikseth.relay.web.dto;

public record StatsResponse(
        long total,
        long pending,
        long delivering,
        long retrying,
        long delivered,
        long dead
) {
}
