package com.finconsent.bank;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.*;

@Service
public class BankWorker {
  private final BankStore store;
  private final ObjectMapper mapper;
  private final RestClient callback;
  private final String secret;
  private final long delay, retryDelay;

  public BankWorker(
      BankStore store,
      ObjectMapper mapper,
      @Value("${app.webhook-url}") String url,
      @Value("${app.webhook-secret}") String secret,
      @Value("${app.delay-ms}") long delay,
      @Value("${app.retry-delay-ms}") long retryDelay) {
    this.store = store;
    this.mapper = mapper;
    this.secret = secret;
    this.delay = delay;
    this.retryDelay = retryDelay;
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(2000);
    factory.setReadTimeout(5000);
    callback = RestClient.builder().baseUrl(url).requestFactory(factory).build();
  }

  @Async("bankExecutor")
  public void process(BankModels.Request request) {
    try {
      Thread.sleep(delay);
      boolean failed = request.simulation() == BankModels.Simulation.FAIL;
      if (!failed) store.results.put(request.requestId(), BankModels.synthetic(request));
      var event =
          new BankModels.Event(
              UUID.randomUUID(),
              request.requestId(),
              failed ? "DATA_FAILED" : "DATA_READY",
              Instant.now());
      String raw = mapper.writeValueAsString(event);
      send(raw, request.requestId());
      if (request.simulation() == BankModels.Simulation.DUPLICATE) send(raw, request.requestId());
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
    } catch (Exception ex) {
      LoggerFactory.getLogger(getClass())
          .error(
              "event=bank_processing_failed request={} type={}",
              request.requestId(),
              ex.getClass().getSimpleName());
    }
  }

  private void send(String raw, UUID id) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    String signature = HexFormat.of().formatHex(mac.doFinal(raw.getBytes(StandardCharsets.UTF_8)));
    for (int attempt = 0; attempt < 3; attempt++) {
      try {
        callback
            .post()
            .header("Content-Type", "application/json")
            .header("X-Bank-Signature", signature)
            .header("X-Correlation-ID", id.toString())
            .body(raw)
            .retrieve()
            .toBodilessEntity();
        LoggerFactory.getLogger(getClass())
            .info("event=webhook_delivered request={} attempt={}", id, attempt + 1);
        return;
      } catch (RestClientException ex) {
        boolean retry =
            ex instanceof ResourceAccessException
                || ex instanceof RestClientResponseException response
                    && response.getStatusCode().is5xxServerError();
        if (!retry || attempt == 2) {
          LoggerFactory.getLogger(getClass())
              .warn(
                  "event=webhook_delivery_failed request={} type={}",
                  id,
                  ex.getClass().getSimpleName());
          return;
        }
        Thread.sleep(retryDelay * (1L << attempt));
      }
    }
  }
}
