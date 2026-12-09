package dev.soumikseth.relay.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HmacSignerTest {

    @Test
    void matchesTheKnownHmacSha256Vector() {
        // HMAC-SHA256("key", "The quick brown fox jumps over the lazy dog")
        HmacSigner signer = new HmacSigner();
        assertEquals(
                "sha256=f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
                signer.sign("key", "The quick brown fox jumps over the lazy dog")
        );
    }
}
