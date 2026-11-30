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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.ResourceAccessException;

class DataRequestServiceTest {
  DataRequestRepository repo;
  FinancialDataRepository data;
  ConsentService consents;
  BankClient bank;
  AuditService audit;
  DataRequestService service;
  DataRequest request;
  User lender;
  Consent consent;

  @BeforeEach
  void setup() {
    repo = mock(DataRequestRepository.class);
    data = mock(FinancialDataRepository.class);
    consents = mock(ConsentService.class);
    bank = mock(BankClient.class);
    audit = mock(AuditService.class);
    service = new DataRequestService(repo, data, consents, bank, audit, mock(JdbcTemplate.class));
    lender = new User();
    lender.role = Role.LENDER;
    consent = new Consent();
    consent.lender = lender;
    consent.status = ConsentStatus.ACTIVE;
    request = new DataRequest();
    request.lender = lender;
    request.consent = consent;
    request.status = RequestStatus.PENDING;
    var location = mock(DataRequestRepository.Location.class);
    when(location.getConsentId()).thenReturn(consent.id);
    when(location.getLenderId()).thenReturn(lender.id);
    when(repo.findLocation(request.id)).thenReturn(Optional.of(location));
    when(repo.findById(request.id)).thenReturn(Optional.of(request));
    when(repo.lockById(request.id)).thenReturn(Optional.of(request));
    when(consents.locked(consent.id)).thenReturn(consent);
  }

  @Test
  void sameKeyAndPayloadReturnsSameRecord() {
    var in =
        new Api.CreateRequest(
            consent.id, Scope.BALANCES, LocalDate.now(), LocalDate.now(), Simulation.NONE);
    request.payloadHash = DataRequestService.fingerprint(in);
    when(repo.findByLenderIdAndIdempotencyKey(lender.id, "key")).thenReturn(Optional.of(request));
    assertEquals(request.id, service.create(lender, "key", in).id());
    verifyNoInteractions(bank);
  }

  @Test
  void changedPayloadConflicts() {
    var in =
        new Api.CreateRequest(
            consent.id, Scope.BALANCES, LocalDate.now(), LocalDate.now(), Simulation.NONE);
    request.payloadHash = "different";
    when(repo.findByLenderIdAndIdempotencyKey(lender.id, "key")).thenReturn(Optional.of(request));
    assertThrows(ApiException.class, () -> service.create(lender, "key", in));
  }

  @Test
  void failedBankCallPersistsFailureOutcome() {
    doThrow(new ResourceAccessException("unavailable")).when(bank).submit(any());
    assertEquals(RequestStatus.FAILED, service.dispatch(lender, request.id).status());
    verify(audit)
        .record(lender.id, consent.id, request.id, "DATA_REQUEST_FAILED", "BANK_UNAVAILABLE");
  }

  @Test
  void revokedConsentPreventsDispatch() {
    consent.status = ConsentStatus.REVOKED;
    assertEquals(RequestStatus.FAILED, service.dispatch(lender, request.id).status());
    verifyNoInteractions(bank);
  }

  @Test
  void anotherLenderCannotReadData() {
    User other = new User();
    other.role = Role.LENDER;
    assertThrows(ApiException.class, () -> service.readData(other, request.id));
    verifyNoInteractions(data);
  }

  @Test
  void notCompletedCannotBeRead() {
    assertThrows(ApiException.class, () -> service.readData(lender, request.id));
    verifyNoInteractions(data);
  }
}
