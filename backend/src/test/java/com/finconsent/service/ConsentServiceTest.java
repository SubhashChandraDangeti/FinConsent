package com.finconsent.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.finconsent.dto.Api;
import com.finconsent.entity.*;
import com.finconsent.exception.ApiException;
import com.finconsent.repository.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;

class ConsentServiceTest {
  ConsentRepository repo;
  UserRepository users;
  AuditService audit;
  ConsentService service;
  User customer, lender;
  Consent consent;

  @BeforeEach
  void setup() {
    repo = mock(ConsentRepository.class);
    users = mock(UserRepository.class);
    audit = mock(AuditService.class);
    service = new ConsentService(repo, users, audit);
    customer = new User();
    customer.role = Role.CUSTOMER;
    lender = new User();
    lender.role = Role.LENDER;
    consent = new Consent();
    consent.customer = customer;
    consent.lender = lender;
    consent.status = ConsentStatus.PENDING;
    consent.expiresAt = Instant.now().plusSeconds(60);
    when(repo.lockById(consent.id)).thenReturn(Optional.of(consent));
  }

  @Test
  void createsPendingConsentForCustomer() {
    when(users.findById(customer.id)).thenReturn(Optional.of(customer));
    var result =
        service.create(
            lender,
            new Api.CreateConsent(
                customer.id,
                "Loan",
                Scope.TRANSACTIONS,
                LocalDate.now().minusDays(10),
                LocalDate.now(),
                Instant.now().plusSeconds(100)));
    assertEquals(ConsentStatus.PENDING, result.status());
    verify(repo).saveAndFlush(any());
  }

  @Test
  void customerApprovesThenRevokes() {
    assertEquals(
        ConsentStatus.ACTIVE,
        service.transition(customer, consent.id, ConsentStatus.ACTIVE).status());
    assertEquals(
        ConsentStatus.REVOKED,
        service.transition(customer, consent.id, ConsentStatus.REVOKED).status());
  }

  @Test
  void customerRejectsPending() {
    assertEquals(
        ConsentStatus.REJECTED,
        service.transition(customer, consent.id, ConsentStatus.REJECTED).status());
    assertThrows(
        ApiException.class, () -> service.transition(customer, consent.id, ConsentStatus.ACTIVE));
  }

  @Test
  void rejectsInvalidTransition() {
    assertThrows(
        ApiException.class, () -> service.transition(customer, consent.id, ConsentStatus.REVOKED));
  }

  @Test
  void rejectsAnotherCustomer() {
    User other = new User();
    other.role = Role.CUSTOMER;
    assertThrows(
        ApiException.class, () -> service.transition(other, consent.id, ConsentStatus.ACTIVE));
    assertEquals(ConsentStatus.PENDING, consent.status);
  }

  @Test
  void expiresBeforeApproval() {
    consent.expiresAt = Instant.now().minusSeconds(1);
    assertThrows(
        ApiException.class, () -> service.transition(customer, consent.id, ConsentStatus.ACTIVE));
    assertEquals(ConsentStatus.EXPIRED, consent.status);
    verify(audit).record(null, consent.id, null, "CONSENT_EXPIRED", "EXPIRED");
  }

  @Test
  void activeAccessRechecksTime() {
    consent.status = ConsentStatus.ACTIVE;
    consent.expiresAt = Instant.now().minusSeconds(1);
    assertThrows(ApiException.class, () -> service.active(consent));
    assertEquals(ConsentStatus.EXPIRED, consent.status);
  }

  @Test
  void ownershipAndRoleAreEnforced() {
    User other = new User();
    other.role = Role.LENDER;
    assertThrows(ApiException.class, () -> service.visible(consent, other));
    assertThrows(
        ApiException.class, () -> service.transition(lender, consent.id, ConsentStatus.ACTIVE));
  }

  @Test
  void rejectsReversedRange() {
    assertThrows(
        ApiException.class,
        () ->
            service.create(
                lender,
                new Api.CreateConsent(
                    customer.id,
                    "Loan",
                    Scope.BALANCES,
                    LocalDate.now(),
                    LocalDate.now().minusDays(1),
                    Instant.now().plusSeconds(20))));
    verify(repo, never()).saveAndFlush(any());
  }
}
