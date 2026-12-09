package dev.soumikseth.relay.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.soumikseth.relay.domain.Endpoint;
import dev.soumikseth.relay.domain.Event;
import dev.soumikseth.relay.domain.EventStatus;
import dev.soumikseth.relay.repo.EndpointRepository;
import dev.soumikseth.relay.repo.EventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class IngestService {

    private final EndpointRepository endpoints;
    private final EventRepository events;
    private final ObjectMapper objectMapper;

    public IngestService(EndpointRepository endpoints, EventRepository events, ObjectMapper objectMapper) {
        this.endpoints = endpoints;
        this.events = events;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Event ingest(String slug, String method, String contentType,
                        Map<String, List<String>> headers, byte[] body) {
        Endpoint endpoint = endpoints.findBySlug(slug)
                .orElseThrow(() -> new NotFoundException("No endpoint with slug '" + slug + "'."));
        if (!endpoint.isActive()) {
            throw new ConflictException("Endpoint '" + slug + "' is paused.");
        }

        String bodyText = body == null || body.length == 0 ? null : new String(body, StandardCharsets.UTF_8);
        String headersJson;
        try {
            headersJson = objectMapper.writeValueAsString(headers);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise request headers", e);
        }

        Instant now = Instant.now();
        Event event = new Event(UUID.randomUUID(), endpoint, method, headersJson, bodyText, contentType,
                EventStatus.PENDING, 0, endpoint.getMaxAttempts(), now, now);
        return events.save(event);
    }
}
