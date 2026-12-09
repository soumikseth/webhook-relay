package dev.soumikseth.relay.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.soumikseth.relay.domain.DeliveryAttempt;
import dev.soumikseth.relay.domain.Event;
import dev.soumikseth.relay.domain.EventStatus;
import dev.soumikseth.relay.repo.DeliveryAttemptRepository;
import dev.soumikseth.relay.repo.EventRepository;
import dev.soumikseth.relay.web.dto.AttemptResponse;
import dev.soumikseth.relay.web.dto.EventDetail;
import dev.soumikseth.relay.web.dto.EventSummary;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class EventQueryService {

    private static final TypeReference<Map<String, List<String>>> HEADERS = new TypeReference<>() {
    };

    private final EventRepository events;
    private final DeliveryAttemptRepository attempts;
    private final ObjectMapper objectMapper;

    public EventQueryService(EventRepository events, DeliveryAttemptRepository attempts, ObjectMapper objectMapper) {
        this.events = events;
        this.attempts = attempts;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<EventSummary> list(UUID endpointId, EventStatus status, int limit) {
        int bounded = Math.clamp(limit, 1, 200);
        return events.search(endpointId, status, PageRequest.of(0, bounded)).stream()
                .map(EventQueryService::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public EventDetail detail(UUID id) {
        Event event = events.findWithEndpoint(id)
                .orElseThrow(() -> new NotFoundException("No event with id " + id));
        List<AttemptResponse> attemptList = attempts.findByEventIdOrderByAttemptNoAsc(id).stream()
                .map(EventQueryService::toAttempt)
                .toList();
        return new EventDetail(toSummary(event), event.getContentType(), parseHeaders(event.getHeadersJson()),
                event.getBody(), attemptList);
    }

    @Transactional
    public EventSummary replay(UUID id) {
        int updated = events.resetForReplay(id, Instant.now(), EventStatus.PENDING);
        if (updated == 0) {
            throw new NotFoundException("No event with id " + id);
        }
        Event event = events.findWithEndpoint(id)
                .orElseThrow(() -> new NotFoundException("No event with id " + id));
        return toSummary(event);
    }

    private Map<String, List<String>> parseHeaders(String json) {
        try {
            return objectMapper.readValue(json, HEADERS);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static EventSummary toSummary(Event event) {
        return new EventSummary(
                event.getId(),
                event.getEndpoint().getId(),
                event.getEndpoint().getSlug(),
                event.getEndpoint().getName(),
                event.getMethod(),
                event.getStatus(),
                event.getAttemptCount(),
                event.getMaxAttempts(),
                event.getReceivedAt(),
                event.getNextAttemptAt(),
                event.getDeliveredAt(),
                event.getLastError()
        );
    }

    private static AttemptResponse toAttempt(DeliveryAttempt attempt) {
        return new AttemptResponse(
                attempt.getAttemptNo(),
                attempt.getStatusCode(),
                attempt.getError(),
                attempt.getResponseBody(),
                attempt.getDurationMs(),
                attempt.getAttemptedAt()
        );
    }
}
