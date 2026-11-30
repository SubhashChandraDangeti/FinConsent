package com.finconsent.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.web.client.*;

class BankClientTest {
  private final BankClient client = new BankClient("http://localhost:1", "demo", 10, 0);

  @Test
  void retriesTransientFailureAtMostThreeTimes() {
    AtomicInteger calls = new AtomicInteger();
    assertThrows(
        ResourceAccessException.class,
        () ->
            client.retry(
                () -> {
                  calls.incrementAndGet();
                  throw new ResourceAccessException("offline");
                }));
    assertEquals(3, calls.get());
  }

  @Test
  void doesNotRetryClientErrors() {
    AtomicInteger calls = new AtomicInteger();
    assertThrows(
        HttpClientErrorException.class,
        () ->
            client.retry(
                () -> {
                  calls.incrementAndGet();
                  throw new HttpClientErrorException(HttpStatus.BAD_REQUEST);
                }));
    assertEquals(1, calls.get());
  }

  @Test
  void recoversAfterTransientFailure() {
    AtomicInteger calls = new AtomicInteger();
    assertEquals(
        "ok",
        client.retry(
            () -> {
              if (calls.incrementAndGet() < 2) throw new ResourceAccessException("offline");
              return "ok";
            }));
    assertEquals(2, calls.get());
  }
}
