package com.finconsent.security;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class WebhookSignatureTest {
  private final String secret = "test-secret-32-characters-minimum-value";

  @Test
  void matchesKnownHmacVector() {
    assertEquals(
        "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
        WebhookSignature.sign("The quick brown fox jumps over the lazy dog", "key"));
  }

  @Test
  void rejectsTamperingAndMalformedSignatures() {
    String raw = "{\"event\":1}";
    String sig = WebhookSignature.sign(raw, secret);
    assertTrue(WebhookSignature.valid(raw, sig, secret));
    assertFalse(WebhookSignature.valid(raw + " ", sig, secret));
    assertFalse(WebhookSignature.valid(raw, null, secret));
    assertFalse(WebhookSignature.valid(raw, "xyz", secret));
    assertFalse(WebhookSignature.valid(raw, sig, "another-secret"));
  }

  @Test
  void rejectsOldAndFutureEvents() {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    assertTrue(WebhookSignature.recent(now.minusSeconds(300), now));
    assertFalse(WebhookSignature.recent(now.minusSeconds(301), now));
    assertFalse(WebhookSignature.recent(now.plusSeconds(301), now));
  }
}
