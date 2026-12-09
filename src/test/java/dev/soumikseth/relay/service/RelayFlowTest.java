package dev.soumikseth.relay.service;

import com.sun.net.httpserver.HttpServer;
import dev.soumikseth.relay.domain.Event;
import dev.soumikseth.relay.domain.EventStatus;
import dev.soumikseth.relay.web.dto.CreateEndpointRequest;
import dev.soumikseth.relay.web.dto.EndpointResponse;
import dev.soumikseth.relay.web.dto.EventSummary;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.profiles.active=h2",
        "relay.worker.interval-ms=3600000",
        "relay.backoff.base-seconds=0",
        "relay.delivery.timeout-seconds=2"
})
class RelayFlowTest {

    private static HttpServer stub;
    private static final AtomicInteger responseStatus = new AtomicInteger(200);
    private static final AtomicReference<String> lastSignature = new AtomicReference<>();
    private static final AtomicReference<String> lastTimestamp = new AtomicReference<>();
    private static final AtomicReference<String> lastBody = new AtomicReference<>();

    @Autowired
    private EndpointService endpointService;

    @Autowired
    private IngestService ingestService;

    @Autowired
    private RelayWorker worker;

    @Autowired
    private EventQueryService queryService;

    @Autowired
    private HmacSigner signer;

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/hook", exchange -> {
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            lastSignature.set(exchange.getRequestHeaders().getFirst("X-Webhook-Signature"));
            lastTimestamp.set(exchange.getRequestHeaders().getFirst("X-Webhook-Timestamp"));
            byte[] response = "ok".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus.get(), response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        stub.start();
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    @BeforeEach
    void reset() {
        responseStatus.set(200);
        lastSignature.set(null);
        lastTimestamp.set(null);
        lastBody.set(null);
    }

    @Test
    void deliversEventAndSignsTheBody() {
        EndpointResponse endpoint = createEndpoint("signing", 3, true);
        Event event = ingest(endpoint.slug(), "{\"hello\":\"world\"}");
        worker.tick();

        EventSummary summary = queryService.detail(event.getId()).summary();
        assertEquals(EventStatus.DELIVERED, summary.status());
        assertEquals(1, summary.attemptCount());
        assertNotNull(summary.deliveredAt());

        String expected = signer.sign("topsecret", lastTimestamp.get() + "." + "{\"hello\":\"world\"}");
        assertEquals(expected, lastSignature.get());
        assertEquals("{\"hello\":\"world\"}", lastBody.get());
    }

    @Test
    void retriesWithBackoffThenMovesToDeadLetter() {
        responseStatus.set(500);
        EndpointResponse endpoint = createEndpoint("failing", 2, true);
        Event event = ingest(endpoint.slug(), "{\"x\":1}");

        worker.tick();
        EventSummary afterFirst = queryService.detail(event.getId()).summary();
        assertEquals(EventStatus.RETRYING, afterFirst.status());
        assertEquals(1, afterFirst.attemptCount());

        worker.tick();
        EventSummary afterSecond = queryService.detail(event.getId()).summary();
        assertEquals(EventStatus.DEAD, afterSecond.status());
        assertEquals(2, afterSecond.attemptCount());
        assertEquals("HTTP 500", afterSecond.lastError());
        assertTrue(queryService.detail(event.getId()).attempts().size() == 2);
    }

    @Test
    void replayResetsAndDeliversAgain() {
        responseStatus.set(500);
        EndpointResponse endpoint = createEndpoint("replay", 1, true);
        Event event = ingest(endpoint.slug(), "{\"retry\":true}");
        worker.tick();
        assertEquals(EventStatus.DEAD, queryService.detail(event.getId()).summary().status());

        queryService.replay(event.getId());
        EventSummary replayed = queryService.detail(event.getId()).summary();
        assertEquals(EventStatus.PENDING, replayed.status());
        assertEquals(0, replayed.attemptCount());

        responseStatus.set(200);
        worker.tick();
        assertEquals(EventStatus.DELIVERED, queryService.detail(event.getId()).summary().status());
    }

    @Test
    void pausedEndpointRejectsIngest() {
        EndpointResponse endpoint = createEndpoint("paused", 3, false);
        assertThrows(ConflictException.class, () -> ingest(endpoint.slug(), "{}"));
    }

    @Test
    void unknownSlugReturnsNotFound() {
        assertThrows(NotFoundException.class, () -> ingest("does-not-exist", "{}"));
    }

    private EndpointResponse createEndpoint(String slugPrefix, int maxAttempts, boolean active) {
        String slug = slugPrefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        String target = "http://127.0.0.1:" + stub.getAddress().getPort() + "/hook";
        return endpointService.create(new CreateEndpointRequest(
                "Test " + slug, slug, target, "topsecret", maxAttempts, active));
    }

    private Event ingest(String slug, String body) {
        return ingestService.ingest(slug, "POST", "application/json",
                Map.of("x-test", List.of("yes")), body.getBytes(StandardCharsets.UTF_8));
    }
}
