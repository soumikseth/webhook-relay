package dev.soumikseth.relay.repo;

import dev.soumikseth.relay.domain.DeliveryAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, Long> {

    List<DeliveryAttempt> findByEventIdOrderByAttemptNoAsc(UUID eventId);

    long countByEventId(UUID eventId);
}
