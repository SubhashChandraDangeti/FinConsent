package com.finconsent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.finconsent.dto.Api;
import com.finconsent.entity.*;
import com.finconsent.exception.ApiException;
import com.finconsent.repository.*;
import com.finconsent.security.WebhookSignature;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

@Service
public class WebhookService {
  private final String secret;
  private final ObjectMapper mapper;
  private final Validator validator;
  private final DataRequestRepository requests;
  private final FinancialDataRepository data;
  private final ConsentService consents;
  private final AuditService audit;
  private final BankClient bank;
  private final JdbcTemplate jdbc;

  public WebhookService(
      @Value("${app.webhook-secret}") String secret,
      ObjectMapper mapper,
      Validator validator,
      DataRequestRepository requests,
      FinancialDataRepository data,
      ConsentService consents,
      AuditService audit,
      BankClient bank,
      JdbcTemplate jdbc) {
    this.secret = secret;
    this.mapper = mapper;
    this.validator = validator;
    this.requests = requests;
    this.data = data;
    this.consents = consents;
    this.audit = audit;
    this.bank = bank;
    this.jdbc = jdbc;
    if (secret.length() < 32)
      throw new IllegalArgumentException("WEBHOOK_SECRET must be at least 32 characters");
  }

  @Transactional
  public String process(byte[] raw, String signature) {
    if (!WebhookSignature.valid(raw, signature, secret))
      throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
    Api.BankEvent event;
    try {
      event = mapper.readValue(raw, Api.BankEvent.class);
    } catch (Exception ex) {
      throw ApiException.bad("Invalid event JSON");
    }
    if (event == null || !validator.validate(event).isEmpty()
        || !WebhookSignature.recent(event.timestamp(), Instant.now()))
      throw ApiException.bad("Invalid event or stale timestamp");
    if (!event.eventType().equals("DATA_READY") && !event.eventType().equals("DATA_FAILED"))
      throw ApiException.bad("Unsupported event type");
    var location = requests.findLocation(event.requestId()).orElseThrow(ApiException::missing);
    Consent c = consents.locked(location.getConsentId());
    DataRequest r = requests.lockById(event.requestId()).orElseThrow();
    int inserted =
        jdbc.update(
            "INSERT INTO webhook_events(id,event_id,request_id,event_type,created_at) VALUES"
                + " (?,?,?,?,now()) ON CONFLICT(event_id) DO NOTHING",
            UUID.randomUUID(),
            event.eventId(),
            r.id,
            event.eventType());
    if (inserted == 0) return "duplicate";
    consents.expire(c);
    if (c.status != ConsentStatus.ACTIVE && r.status != RequestStatus.COMPLETED) {
      failInactive(c, r);
    } else if (r.status != RequestStatus.COMPLETED) {
      if (event.eventType().equals("DATA_FAILED")) {
        r.status = RequestStatus.FAILED;
        r.failureReason = "Mock bank reported failure";
        audit.record(null, c.id, r.id, "DATA_REQUEST_FAILED", "BANK_FAILURE");
      } else {
        String payload;
        try {
          payload = bank.data(r.id);
        } catch (RestClientException ex) {
          throw new ApiException(HttpStatus.BAD_GATEWAY, "Bank data temporarily unavailable");
        }
        // Failure rolls back event reservation; a bank retry can safely try again.
        try {
          if (payload == null
              || !mapper.readTree(payload).path("requestId").asText().equals(r.id.toString()))
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Bank response request mismatch");
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
          throw new ApiException(HttpStatus.BAD_GATEWAY, "Invalid bank JSON");
        }
        // The lease can expire while the bank call is in progress, even with the row locked.
        if (consents.expire(c)) {
          failInactive(c, r);
        } else {
          if (data.findByRequestId(r.id).isEmpty()) {
            FinancialData result = new FinancialData();
            result.request = r;
            result.payload = payload;
            data.save(result);
          }
          r.status = RequestStatus.COMPLETED;
          r.failureReason = null;
        }
      }
    }
    audit.record(null, c.id, r.id, "WEBHOOK_PROCESSED", r.status.name());
    return "processed";
  }

  private void failInactive(Consent consent, DataRequest request) {
    request.status = RequestStatus.FAILED;
    request.failureReason = "Consent inactive at callback";
    audit.record(null, consent.id, request.id, "DATA_REQUEST_FAILED", "CONSENT_INACTIVE");
  }
}
