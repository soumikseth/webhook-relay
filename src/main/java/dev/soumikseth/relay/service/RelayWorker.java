package dev.soumikseth.relay.service;

import dev.soumikseth.relay.domain.EventStatus;
import dev.soumikseth.relay.repo.EventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Polls for due events and drives deliveries. Multiple instances can run
 * safely: {@link EventRepository#claim} is a compare-and-set, so only one
 * worker wins each row.
 */
@Component
@ConditionalOnProperty(name = "relay.worker.enabled", havingValue = "true", matchIfMissing = true)
public class RelayWorker {

    private static final Logger log = LoggerFactory.getLogger(RelayWorker.class);
    private static final List<EventStatus> CLAIMABLE = List.of(EventStatus.PENDING, EventStatus.RETRYING);

    private final EventRepository events;
    private final DeliveryService delivery;
    private final int batchSize;
    private final long staleAfterSeconds;
    private final String workerId = "worker-" + UUID.randomUUID().toString().substring(0, 8);

    public RelayWorker(EventRepository events,
                       DeliveryService delivery,
                       @Value("${relay.worker.batch-size:20}") int batchSize,
                       @Value("${relay.worker.stale-after-seconds:120}") long staleAfterSeconds) {
        this.events = events;
        this.delivery = delivery;
        this.batchSize = batchSize;
        this.staleAfterSeconds = staleAfterSeconds;
    }

    @Scheduled(fixedDelayString = "${relay.worker.interval-ms:2000}")
    public void tick() {
        Instant now = Instant.now();
        int released = events.releaseStale(now, now.minusSeconds(staleAfterSeconds),
                EventStatus.DELIVERING, EventStatus.RETRYING);
        if (released > 0) {
            log.warn("released {} stale deliveries from previous workers", released);
        }

        List<UUID> due = events.findDueIds(CLAIMABLE, now, PageRequest.of(0, batchSize));
        for (UUID eventId : due) {
            int claimed = events.claim(eventId, workerId, now, CLAIMABLE, EventStatus.DELIVERING);
            if (claimed == 1) {
                try {
                    delivery.deliver(eventId);
                } catch (RuntimeException e) {
                    log.error("delivery of {} failed unexpectedly", eventId, e);
                }
            }
        }
    }
}
