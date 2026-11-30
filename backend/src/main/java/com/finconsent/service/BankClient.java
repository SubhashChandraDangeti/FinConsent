package com.finconsent.service;

import com.finconsent.dto.Api;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;

@Component
public class BankClient {
  private final RestClient client;
  private final long delay;

  public BankClient(
      @Value("${app.bank-url}") String url,
      @Value("${app.bank-token}") String token,
      @Value("${app.timeout-ms}") int timeout,
      @Value("${app.retry-delay-ms}") long delay) {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(timeout);
    factory.setReadTimeout(timeout);
    client =
        RestClient.builder()
            .baseUrl(url)
            .requestFactory(factory)
            .defaultHeader("X-Bank-Token", token)
            .build();
    this.delay = delay;
  }

  public void submit(Api.BankRequest request) {
    retry(
        () -> {
          client
              .post()
              .uri("/bank/requests")
              .header(
                  "X-Correlation-ID",
                  java.util.Objects.toString(
                      MDC.get("correlationId"), request.requestId().toString()))
              .body(request)
              .retrieve()
              .toBodilessEntity();
          return true;
        });
  }

  public String data(UUID id) {
    return retry(
        () -> client.get().uri("/bank/requests/{id}/data", id).retrieve().body(String.class));
  }

  <T> T retry(Supplier<T> operation) {
    for (int attempt = 0; ; attempt++) {
      try {
        return operation.get();
      } catch (RestClientException ex) {
        boolean transientFailure =
            ex instanceof ResourceAccessException
                || ex instanceof RestClientResponseException response
                    && response.getStatusCode().is5xxServerError();
        if (!transientFailure || attempt == 2) throw ex;
        LoggerFactory.getLogger(getClass())
            .warn(
                "event=bank_retry attempt={} correlationId={} type={}",
                attempt + 1,
                MDC.get("correlationId"),
                ex.getClass().getSimpleName());
        try {
          Thread.sleep(delay * (1L << attempt));
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException("Retry interrupted", interrupted);
        }
      }
    }
  }
}
