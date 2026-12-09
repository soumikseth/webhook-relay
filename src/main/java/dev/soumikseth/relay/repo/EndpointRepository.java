package dev.soumikseth.relay.repo;

import dev.soumikseth.relay.domain.Endpoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EndpointRepository extends JpaRepository<Endpoint, UUID> {

    Optional<Endpoint> findBySlug(String slug);

    boolean existsBySlug(String slug);
}
