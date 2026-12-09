package dev.soumikseth.relay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "delivery_attempt")
public class DeliveryAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "attempt_no", nullable = false)
    private int attemptNo;

    @Column(name = "status_code")
    private Integer statusCode;

    @Column(columnDefinition = "text")
    private String error;

    @Column(name = "response_body", columnDefinition = "text")
    private String responseBody;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt;

    protected DeliveryAttempt() {
    }

    public DeliveryAttempt(UUID eventId, int attemptNo, Integer statusCode, String error, String responseBody,
                           long durationMs, Instant attemptedAt) {
        this.eventId = eventId;
        this.attemptNo = attemptNo;
        this.statusCode = statusCode;
        this.error = error;
        this.responseBody = responseBody;
        this.durationMs = durationMs;
        this.attemptedAt = attemptedAt;
    }

    public Long getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public int getAttemptNo() {
        return attemptNo;
    }

    public Integer getStatusCode() {
        return statusCode;
    }

    public String getError() {
        return error;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public Instant getAttemptedAt() {
        return attemptedAt;
    }
}
