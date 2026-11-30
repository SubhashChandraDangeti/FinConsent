package com.finconsent.service;

import com.finconsent.dto.Api;
import com.finconsent.entity.*;
import com.finconsent.exception.ApiException;
import com.finconsent.repository.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConsentService {
  private final ConsentRepository consents;
  private final UserRepository users;
  private final AuditService audit;

  public ConsentService(ConsentRepository consents, UserRepository users, AuditService audit) {
    this.consents = consents;
    this.users = users;
    this.audit = audit;
  }

  public void role(User actor, Role expected) {
    if (actor.role != expected) throw ApiException.forbidden();
  }

  public void visible(Consent c, User actor) {
    if (actor.role != Role.ADMIN
        && !c.customer.getId().equals(actor.id)
        && !c.lender.getId().equals(actor.id)) throw ApiException.forbidden();
  }

  public Consent locked(UUID id) {
    // A request may already hold a lazy Consent proxy in this persistence context.
    // Unwrap it before reading/mutating fields; proxies intercept getters, not field access.
    return (Consent)
        org.hibernate.Hibernate.unproxy(consents.lockById(id).orElseThrow(ApiException::missing));
  }

  public boolean expire(Consent c) {
    if ((c.status == ConsentStatus.PENDING || c.status == ConsentStatus.ACTIVE)
        && !c.expiresAt.isAfter(Instant.now())) {
      c.status = ConsentStatus.EXPIRED;
      audit.record(null, c.id, null, "CONSENT_EXPIRED", "EXPIRED");
      return true;
    }
    return false;
  }

  public void active(Consent c) {
    expire(c);
    if (c.status != ConsentStatus.ACTIVE)
      throw ApiException.conflict("Consent is not active (" + c.status + ")");
  }

  @Transactional
  public Api.ConsentView create(User actor, Api.CreateConsent in) {
    role(actor, Role.LENDER);
    if (in.fromDate().isAfter(in.toDate())
        || in.toDate().isAfter(LocalDate.now())
        || !in.expiresAt().isAfter(Instant.now()))
      throw ApiException.bad("Invalid date range or expiry");
    User customer = users.findById(in.customerId()).orElseThrow(ApiException::missing);
    if (customer.role != Role.CUSTOMER) throw ApiException.bad("Customer identifier required");
    Consent c = new Consent();
    c.customer = customer;
    c.lender = actor;
    c.purpose = in.purpose().trim();
    c.scope = in.scope();
    c.fromDate = in.fromDate();
    c.toDate = in.toDate();
    c.expiresAt = in.expiresAt();
    c.status = ConsentStatus.PENDING;
    consents.saveAndFlush(c);
    audit.record(actor.id, c.id, null, "CONSENT_CREATED", "PENDING");
    return Api.ConsentView.of(c);
  }

  @Transactional
  public List<Api.ConsentView> list(User actor) {
    // Lock and refresh each consent before lazy expiry to avoid racing a customer decision.
    List<UUID> ids = actor.role == Role.ADMIN ? consents.allIds() : consents.visibleIds(actor.id);
    return ids.stream()
        .map(id -> get(actor, id))
        .sorted(Comparator.comparing(Api.ConsentView::createdAt).reversed())
        .toList();
  }

  @Transactional
  public Api.ConsentView get(User actor, UUID id) {
    Consent c = locked(id);
    visible(c, actor);
    expire(c);
    return Api.ConsentView.of(c);
  }

  @Transactional(noRollbackFor = ApiException.class)
  public Api.ConsentView transition(User actor, UUID id, ConsentStatus target) {
    role(actor, Role.CUSTOMER);
    Consent c = locked(id);
    if (!c.customer.getId().equals(actor.id)) throw ApiException.forbidden();
    expire(c);
    boolean valid =
        c.status == ConsentStatus.PENDING
                && (target == ConsentStatus.ACTIVE || target == ConsentStatus.REJECTED)
            || c.status == ConsentStatus.ACTIVE && target == ConsentStatus.REVOKED;
    if (!valid)
      throw ApiException.conflict("Invalid consent transition: " + c.status + " to " + target);
    c.status = target;
    String action =
        switch (target) {
          case ACTIVE -> "CONSENT_APPROVED";
          case REJECTED -> "CONSENT_REJECTED";
          case REVOKED -> "CONSENT_REVOKED";
          default -> throw ApiException.bad("Invalid target");
        };
    audit.record(actor.id, c.id, null, action, target.name());
    return Api.ConsentView.of(c);
  }
}
