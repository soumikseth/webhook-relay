package dev.soumikseth.relay.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Exponential backoff: base, 2x, 4x, ... capped at max. Attempt 1 (the first
 * delivery) has no delay; the delay is applied only after a failure.
 */
@Component
public class BackoffPolicy {

    private final long baseSeconds;
    private final long maxSeconds;

    public BackoffPolicy(@Value("${relay.backoff.base-seconds:2}") long baseSeconds,
                         @Value("${relay.backoff.max-seconds:300}") long maxSeconds) {
        this.baseSeconds = Math.max(0, baseSeconds);
        this.maxSeconds = Math.max(this.baseSeconds, maxSeconds);
    }

    public Duration delayAfterFailure(int failedAttempt) {
        if (failedAttempt <= 0) {
            return Duration.ZERO;
        }
        long seconds = baseSeconds;
        for (int i = 1; i < failedAttempt && seconds < maxSeconds; i++) {
            seconds = Math.min(maxSeconds, seconds * 2);
        }
        return Duration.ofSeconds(seconds);
    }
}
