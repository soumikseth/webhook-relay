package dev.soumikseth.relay.service;

import dev.soumikseth.relay.domain.EventStatus;
import dev.soumikseth.relay.repo.EventRepository;
import dev.soumikseth.relay.web.dto.StatsResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StatsService {

    private final EventRepository events;

    public StatsService(EventRepository events) {
        this.events = events;
    }

    @Transactional(readOnly = true)
    public StatsResponse stats() {
        return new StatsResponse(
                events.count(),
                events.countByStatus(EventStatus.PENDING),
                events.countByStatus(EventStatus.DELIVERING),
                events.countByStatus(EventStatus.RETRYING),
                events.countByStatus(EventStatus.DELIVERED),
                events.countByStatus(EventStatus.DEAD)
        );
    }
}
