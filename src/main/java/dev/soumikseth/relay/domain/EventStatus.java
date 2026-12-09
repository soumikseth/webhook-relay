package dev.soumikseth.relay.domain;

public enum EventStatus {
    PENDING,
    DELIVERING,
    RETRYING,
    DELIVERED,
    DEAD
}
