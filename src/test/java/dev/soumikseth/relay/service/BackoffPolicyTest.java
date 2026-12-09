package dev.soumikseth.relay.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BackoffPolicyTest {

    @Test
    void doublesEachAttemptUntilTheCap() {
        BackoffPolicy policy = new BackoffPolicy(2, 10);

        assertEquals(Duration.ofSeconds(2), policy.delayAfterFailure(1));
        assertEquals(Duration.ofSeconds(4), policy.delayAfterFailure(2));
        assertEquals(Duration.ofSeconds(8), policy.delayAfterFailure(3));
        assertEquals(Duration.ofSeconds(10), policy.delayAfterFailure(4));
        assertEquals(Duration.ofSeconds(10), policy.delayAfterFailure(9));
    }

    @Test
    void zeroBaseMeansImmediateRetries() {
        BackoffPolicy policy = new BackoffPolicy(0, 300);
        assertEquals(Duration.ZERO, policy.delayAfterFailure(1));
        assertEquals(Duration.ZERO, policy.delayAfterFailure(5));
    }
}
