package dev.soumikseth.relay.repo;

import dev.soumikseth.relay.domain.Event;
import dev.soumikseth.relay.domain.EventStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {

    @EntityGraph(attributePaths = "endpoint")
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findWithEndpoint(@Param("id") UUID id);

    @EntityGraph(attributePaths = "endpoint")
    @Query("""
            select e from Event e
            where (:endpointId is null or e.endpoint.id = :endpointId)
              and (:status is null or e.status = :status)
            order by e.receivedAt desc
            """)
    List<Event> search(@Param("endpointId") UUID endpointId,
                       @Param("status") EventStatus status,
                       Pageable pageable);

    @Query("""
            select e.id from Event e
            where e.status in :statuses and e.nextAttemptAt <= :now
            order by e.nextAttemptAt asc
            """)
    List<UUID> findDueIds(@Param("statuses") Collection<EventStatus> statuses,
                          @Param("now") Instant now,
                          Pageable pageable);

    /**
     * Optimistic compare-and-set claim. Portable across PostgreSQL and H2 and
     * safe with several workers: only one update can move a given row out of
     * PENDING/RETRYING, so a lost race simply returns 0.
     */
    @Transactional
    @Modifying
    @Query("""
            update Event e
            set e.status = :claimedStatus, e.claimedBy = :worker, e.claimedAt = :now
            where e.id = :id
              and e.status in :claimable
              and e.nextAttemptAt <= :now
            """)
    int claim(@Param("id") UUID id,
              @Param("worker") String worker,
              @Param("now") Instant now,
              @Param("claimable") Collection<EventStatus> claimable,
              @Param("claimedStatus") EventStatus claimedStatus);

    /** A worker that dies mid-delivery leaves rows stuck in DELIVERING. */
    @Transactional
    @Modifying
    @Query("""
            update Event e
            set e.status = :retrying, e.claimedBy = null, e.claimedAt = null, e.nextAttemptAt = :now
            where e.status = :delivering and e.claimedAt < :cutoff
            """)
    int releaseStale(@Param("now") Instant now,
                     @Param("cutoff") Instant cutoff,
                     @Param("delivering") EventStatus delivering,
                     @Param("retrying") EventStatus retrying);

    @Transactional
    @Modifying
    @Query("""
            update Event e
            set e.status = :status, e.attemptCount = :attemptCount, e.nextAttemptAt = null,
                e.lastError = null, e.deliveredAt = :deliveredAt, e.claimedBy = null, e.claimedAt = null
            where e.id = :id
            """)
    int finishDelivered(@Param("id") UUID id,
                        @Param("attemptCount") int attemptCount,
                        @Param("deliveredAt") Instant deliveredAt,
                        @Param("status") EventStatus status);

    @Transactional
    @Modifying
    @Query("""
            update Event e
            set e.status = :status, e.attemptCount = :attemptCount, e.nextAttemptAt = :nextAttemptAt,
                e.lastError = :lastError, e.claimedBy = null, e.claimedAt = null
            where e.id = :id
            """)
    int finishFailed(@Param("id") UUID id,
                     @Param("status") EventStatus status,
                     @Param("attemptCount") int attemptCount,
                     @Param("nextAttemptAt") Instant nextAttemptAt,
                     @Param("lastError") String lastError);

    @Transactional
    @Modifying
    @Query("""
            update Event e
            set e.status = :pending, e.attemptCount = 0, e.nextAttemptAt = :now, e.lastError = null,
                e.deliveredAt = null, e.claimedBy = null, e.claimedAt = null
            where e.id = :id
            """)
    int resetForReplay(@Param("id") UUID id,
                       @Param("now") Instant now,
                       @Param("pending") EventStatus pending);

    long countByStatus(EventStatus status);
}
