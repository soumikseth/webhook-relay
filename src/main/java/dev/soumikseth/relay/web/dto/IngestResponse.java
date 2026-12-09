package dev.soumikseth.relay.web.dto;

import dev.soumikseth.relay.domain.EventStatus;

import java.util.UUID;

public record IngestResponse(UUID id, EventStatus status) {
}
