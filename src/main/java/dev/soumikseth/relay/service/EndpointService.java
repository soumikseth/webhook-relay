package dev.soumikseth.relay.service;

import dev.soumikseth.relay.domain.Endpoint;
import dev.soumikseth.relay.repo.EndpointRepository;
import dev.soumikseth.relay.web.dto.CreateEndpointRequest;
import dev.soumikseth.relay.web.dto.EndpointResponse;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class EndpointService {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{1,63}$");

    private final EndpointRepository endpoints;

    public EndpointService(EndpointRepository endpoints) {
        this.endpoints = endpoints;
    }

    @Transactional(readOnly = true)
    public List<EndpointResponse> list() {
        return endpoints.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(EndpointService::toResponse)
                .toList();
    }

    @Transactional
    public EndpointResponse create(CreateEndpointRequest request) {
        String slug = normaliseSlug(request.slug(), request.name());
        if (endpoints.existsBySlug(slug)) {
            throw new ConflictException("Slug '" + slug + "' is already in use.");
        }
        String targetUrl = validateTargetUrl(request.targetUrl());
        String secret = blankToNull(request.secret());
        int maxAttempts = request.maxAttempts() == null ? 6 : request.maxAttempts();
        boolean active = request.active() == null || request.active();

        Endpoint endpoint = new Endpoint(UUID.randomUUID(), slug, request.name().trim(), targetUrl, secret,
                active, maxAttempts, Instant.now());
        return toResponse(endpoints.save(endpoint));
    }

    @Transactional
    public void delete(UUID id) {
        if (!endpoints.existsById(id)) {
            throw new NotFoundException("No endpoint with id " + id);
        }
        endpoints.deleteById(id);
    }

    private static EndpointResponse toResponse(Endpoint endpoint) {
        return new EndpointResponse(
                endpoint.getId(),
                endpoint.getSlug(),
                endpoint.getName(),
                endpoint.getTargetUrl(),
                endpoint.isActive(),
                endpoint.getSecret() != null && !endpoint.getSecret().isBlank(),
                endpoint.getMaxAttempts(),
                endpoint.getCreatedAt()
        );
    }

    private static String normaliseSlug(String provided, String name) {
        String slug = provided == null || provided.isBlank() ? slugify(name) : provided.trim().toLowerCase(Locale.ROOT);
        if (slug.isBlank()) {
            slug = "endpoint-" + UUID.randomUUID().toString().substring(0, 8);
        }
        if (!SLUG.matcher(slug).matches()) {
            throw new BadRequestException(
                    "Slug must be 2-64 characters of lowercase letters, digits and hyphens, and start with a letter or digit.");
        }
        return slug;
    }

    private static String slugify(String value) {
        String slug = value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (slug.length() > 64) {
            slug = slug.substring(0, 64).replaceAll("-+$", "");
        }
        return slug;
    }

    private static String validateTargetUrl(String raw) {
        try {
            URI uri = URI.create(raw.trim());
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null) {
                throw new BadRequestException("targetUrl must be an absolute http(s) URL.");
            }
            return uri.toString();
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("targetUrl is not a valid URL.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
