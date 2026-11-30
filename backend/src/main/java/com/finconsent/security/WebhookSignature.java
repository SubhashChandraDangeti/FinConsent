package com.finconsent.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class WebhookSignature {
  private WebhookSignature() {}

  public static String sign(String body, String secret) {
    return sign(body.getBytes(StandardCharsets.UTF_8), secret);
  }

  private static String sign(byte[] body, String secret) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(body));
    } catch (Exception ex) {
      throw new IllegalStateException("Cannot compute signature", ex);
    }
  }

  public static boolean valid(String body, String signature, String secret) {
    return valid(body.getBytes(StandardCharsets.UTF_8), signature, secret);
  }

  public static boolean valid(byte[] body, String signature, String secret) {
    if (signature == null || !signature.matches("[0-9a-f]{64}")) return false;
    return MessageDigest.isEqual(
        sign(body, secret).getBytes(StandardCharsets.US_ASCII),
        signature.getBytes(StandardCharsets.US_ASCII));
  }

  public static boolean recent(Instant timestamp, Instant now) {
    return timestamp != null
        && Duration.between(timestamp, now).abs().compareTo(Duration.ofMinutes(5)) <= 0;
  }
}
