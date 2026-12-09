package dev.soumikseth.relay.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateEndpointRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 64) String slug,
        @NotBlank @Size(max = 2048) String targetUrl,
        @Size(max = 255) String secret,
        @Min(1) @Max(20) Integer maxAttempts,
        Boolean active
) {
}
