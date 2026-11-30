package com.finconsent.service;

import com.finconsent.dto.Api;
import com.finconsent.entity.*;
import com.finconsent.exception.ApiException;
import com.finconsent.repository.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

@Service
public class DataRequestService {
  private final DataRequestRepository requests;
  private final FinancialDataRepository data;
  private final ConsentService consents;
  private final BankClient bank;
  private final AuditService audit;
  private final JdbcTemplate jdbc;

  public DataRequestService(
      DataRequestRepository requests,
      FinancialDataRepository data,
      ConsentService consents,
      BankClient bank,
      AuditService audit,
      JdbcTemplate jdbc) {
    this.requests = requests;
    this.data = data;
    this.consents = consents;
    this.bank = bank;
    this.audit = audit;
    this.jdbc = jdbc;
  }

  public static String fingerprint(Api.CreateRequest in) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(
                      (in.consentId()
                              + "|"
                              + in.scope()
                              + "|"
                              + in.fromDate()
                              + "|"
                              + in.toDate()
                              + "|"
                              + in.simulation())
                          .getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  @Transactional(noRollbackFor = ApiException.class)
  public Api.RequestView create(User actor, String key, Api.CreateRequest in) {
    consents.role(actor, Role.LENDER);
    if (key == null || !key.matches("[A-Za-z0-9._:-]{1,100}"))
      throw ApiException.bad("Idempotency-Key must be 1-100 safe ASCII characters");
    String hash = fingerprint(in);
    Optional<DataRequest> existing = requests.findByLenderIdAndIdempotencyKey(actor.id, key);
    if (existing.isPresent()) return samePayload(existing.get(), hash);
    Consent c = consents.locked(in.consentId());
    if (!c.lender.getId().equals(actor.id)) throw ApiException.forbidden();
    consents.active(c);
    if (in.scope() != c.scope
        || in.fromDate().isBefore(c.fromDate)
        || in.toDate().isAfter(c.toDate)
        || in.fromDate().isAfter(in.toDate()))
      throw ApiException.bad("Requested scope/range exceeds consent");
    UUID id = UUID.randomUUID();
    // ON CONFLICT waits for concurrent inserts and avoids a failed JPA transaction.
    int inserted =
        jdbc.update(
            "INSERT INTO"
                + " financial_data_requests(id,consent_id,lender_id,idempotency_key,payload_hash,scope,from_date,to_date,simulation,status,created_at)"
                + " VALUES (?,?,?,?,?,?,?,?,?,'PENDING',now()) ON"
                + " CONFLICT(lender_id,idempotency_key) DO NOTHING",
            id,
            c.id,
            actor.id,
            key,
            hash,
            in.scope().name(),
            in.fromDate(),
            in.toDate(),
            in.simulation().name());
    DataRequest r = requests.findByLenderIdAndIdempotencyKey(actor.id, key).orElseThrow();
    if (inserted == 1) audit.record(actor.id, c.id, r.id, "DATA_REQUEST_CREATED", "PENDING");
    return samePayload(r, hash);
  }

  private Api.RequestView samePayload(DataRequest r, String hash) {
    if (!r.payloadHash.equals(hash))
      throw ApiException.conflict("Idempotency key reused with different payload");
    return Api.RequestView.of(r);
  }

  private DataRequest owned(User actor, UUID id) {
    DataRequest r = requests.findById(id).orElseThrow(ApiException::missing);
    if (actor.role != Role.ADMIN && !r.lender.getId().equals(actor.id))
      throw ApiException.forbidden();
    return r;
  }

  private UUID ownedConsentId(User actor, UUID id) {
    var location = requests.findLocation(id).orElseThrow(ApiException::missing);
    if (!location.getLenderId().equals(actor.id)) throw ApiException.forbidden();
    return location.getConsentId();
  }

  @Transactional
  public Api.RequestView dispatch(User actor, UUID id) {
    consents.role(actor, Role.LENDER);
    Consent c = consents.locked(ownedConsentId(actor, id));
    DataRequest r = requests.lockById(id).orElseThrow();
    if (r.status != RequestStatus.PENDING) return Api.RequestView.of(r);
    consents.expire(c);
    if (c.status != ConsentStatus.ACTIVE) {
      r.status = RequestStatus.FAILED;
      r.failureReason = "Consent is not active";
      audit.record(actor.id, c.id, id, "DATA_REQUEST_FAILED", "CONSENT_INACTIVE");
      return Api.RequestView.of(r);
    }
    // Hold consent row through dispatch so revoke and dispatch have a clear ordering.
    try {
      bank.submit(new Api.BankRequest(r.id, r.scope, r.fromDate, r.toDate, r.simulation));
      r.status = RequestStatus.PROCESSING;
    } catch (RestClientException ex) {
      r.status = RequestStatus.FAILED;
      r.failureReason = "Bank dispatch failed; outcome may be uncertain";
      audit.record(actor.id, c.id, id, "DATA_REQUEST_FAILED", "BANK_UNAVAILABLE");
    }
    return Api.RequestView.of(r);
  }

  @Transactional(readOnly = true)
  public List<Api.RequestView> list(User actor) {
    if (actor.role != Role.LENDER && actor.role != Role.ADMIN) throw ApiException.forbidden();
    return (actor.role == Role.ADMIN
            ? requests.findAllByOrderByCreatedAtDesc()
            : requests.findByLenderIdOrderByCreatedAtDesc(actor.id))
        .stream().map(Api.RequestView::of).toList();
  }

  @Transactional(readOnly = true)
  public Api.RequestView get(User actor, UUID id) {
    return Api.RequestView.of(owned(actor, id));
  }

  @Transactional(noRollbackFor = ApiException.class)
  public String readData(User actor, UUID id) {
    consents.role(actor, Role.LENDER);
    Consent c = consents.locked(ownedConsentId(actor, id));
    consents.active(c);
    DataRequest r = requests.findById(id).orElseThrow();
    if (r.status != RequestStatus.COMPLETED)
      throw ApiException.conflict("Financial data is not completed");
    String payload = data.findByRequestId(id).orElseThrow(ApiException::missing).payload;
    audit.record(actor.id, c.id, id, "FINANCIAL_DATA_ACCESSED", "SUCCESS");
    return payload;
  }
}
