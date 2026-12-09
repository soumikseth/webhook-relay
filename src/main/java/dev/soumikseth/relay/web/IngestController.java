package dev.soumikseth.relay.web;

import dev.soumikseth.relay.domain.Event;
import dev.soumikseth.relay.service.IngestService;
import dev.soumikseth.relay.service.PayloadTooLargeException;
import dev.soumikseth.relay.web.dto.IngestResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class IngestController {

    private final IngestService ingest;
    private final long maxBodyBytes;

    public IngestController(IngestService ingest,
                            @Value("${relay.ingest.max-body-bytes:1048576}") long maxBodyBytes) {
        this.ingest = ingest;
        this.maxBodyBytes = maxBodyBytes;
    }

    @RequestMapping(value = "/in/{slug}", method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH})
    public ResponseEntity<IngestResponse> ingest(@PathVariable String slug,
                                                 HttpServletRequest request,
                                                 @RequestBody(required = false) byte[] body) {
        if (request.getContentLengthLong() > maxBodyBytes) {
            throw new PayloadTooLargeException("Request body exceeds " + maxBodyBytes + " bytes.");
        }
        if (body != null && body.length > maxBodyBytes) {
            throw new PayloadTooLargeException("Request body exceeds " + maxBodyBytes + " bytes.");
        }

        Map<String, List<String>> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        if (names != null) {
            while (names.hasMoreElements()) {
                String name = names.nextElement();
                headers.put(name, Collections.list(request.getHeaders(name)));
            }
        }

        Event event = ingest.ingest(slug, request.getMethod(), request.getContentType(), headers, body);
        return ResponseEntity.accepted()
                .location(URI.create("/api/events/" + event.getId()))
                .body(new IngestResponse(event.getId(), event.getStatus()));
    }
}
