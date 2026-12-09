package dev.soumikseth.relay.web;

import dev.soumikseth.relay.domain.EventStatus;
import dev.soumikseth.relay.service.BadRequestException;
import dev.soumikseth.relay.service.EventQueryService;
import dev.soumikseth.relay.web.dto.EventDetail;
import dev.soumikseth.relay.web.dto.EventSummary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventQueryService events;

    public EventController(EventQueryService events) {
        this.events = events;
    }

    @GetMapping
    public List<EventSummary> list(@RequestParam(required = false) UUID endpointId,
                                   @RequestParam(required = false) String status,
                                   @RequestParam(defaultValue = "50") int limit) {
        return events.list(endpointId, parseStatus(status), limit);
    }

    @GetMapping("/{id}")
    public EventDetail detail(@PathVariable UUID id) {
        return events.detail(id);
    }

    @PostMapping("/{id}/replay")
    public EventSummary replay(@PathVariable UUID id) {
        return events.replay(id);
    }

    private static EventStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return EventStatus.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown status '" + raw + "'.");
        }
    }
}
