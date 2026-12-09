package dev.soumikseth.relay.web.dto;

import java.util.List;
import java.util.Map;

public record EventDetail(
        EventSummary summary,
        String contentType,
        Map<String, List<String>> headers,
        String body,
        List<AttemptResponse> attempts
) {
}
