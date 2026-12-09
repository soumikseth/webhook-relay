package dev.soumikseth.relay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "endpoint")
public class Endpoint {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String slug;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "target_url", nullable = false, length = 2048)
    private String targetUrl;

    @Column(length = 255)
    private String secret;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 6;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Endpoint() {
    }

    public Endpoint(UUID id, String slug, String name, String targetUrl, String secret, boolean active,
                    int maxAttempts, Instant createdAt) {
        this.id = id;
        this.slug = slug;
        this.name = name;
        this.targetUrl = targetUrl;
        this.secret = secret;
        this.active = active;
        this.maxAttempts = maxAttempts;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public String getSecret() {
        return secret;
    }

    public boolean isActive() {
        return active;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
