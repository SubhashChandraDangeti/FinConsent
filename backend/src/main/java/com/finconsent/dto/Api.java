package com.finconsent.dto;

import com.finconsent.entity.*;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.UUID;

public final class Api {
  private Api() {}

  public record Register(
      @Email @NotBlank @Size(max = 255) String email,
      @NotBlank @Size(min = 10, max = 72) String password,
      @NotBlank @Size(max = 100) String name) {}

  public record Login(@Email @NotBlank String email, @NotBlank @Size(max = 72) String password) {}

  public record UserView(UUID id, String email, String name, Role role) {
    public static UserView of(User u) {
      return new UserView(u.id, u.email, u.name, u.role);
    }
  }

  public record Token(String token, UserView user) {}

  public record CreateConsent(
      @NotNull UUID customerId,
      @NotBlank @Size(max = 255) String purpose,
      @NotNull Scope scope,
      @NotNull @PastOrPresent LocalDate fromDate,
      @NotNull @PastOrPresent LocalDate toDate,
      @NotNull @Future Instant expiresAt) {}

  public record ConsentView(
      UUID id,
      UUID customerId,
      String customerName,
      UUID lenderId,
      String lenderName,
      String purpose,
      Scope scope,
      LocalDate fromDate,
      LocalDate toDate,
      Instant createdAt,
      Instant expiresAt,
      ConsentStatus status) {
    public static ConsentView of(Consent c) {
      return new ConsentView(
          c.id,
          c.customer.getId(),
          c.customer.getName(),
          c.lender.getId(),
          c.lender.getName(),
          c.purpose,
          c.scope,
          c.fromDate,
          c.toDate,
          c.createdAt,
          c.expiresAt,
          c.status);
    }
  }

  public record CreateRequest(
      @NotNull UUID consentId,
      @NotNull Scope scope,
      @NotNull LocalDate fromDate,
      @NotNull LocalDate toDate,
      @NotNull Simulation simulation) {}

  public record RequestView(
      UUID id,
      UUID consentId,
      Scope scope,
      LocalDate fromDate,
      LocalDate toDate,
      RequestStatus status,
      String failureReason,
      Instant createdAt) {
    public static RequestView of(DataRequest r) {
      return new RequestView(
          r.id,
          r.consent.getId(),
          r.scope,
          r.fromDate,
          r.toDate,
          r.status,
          r.failureReason,
          r.createdAt);
    }
  }

  public record BankRequest(
      UUID requestId, Scope scope, LocalDate fromDate, LocalDate toDate, Simulation simulation) {}

  public record BankEvent(
      @NotNull UUID eventId,
      @NotNull UUID requestId,
      @NotBlank String eventType,
      @NotNull Instant timestamp) {}

  public record AuditView(
      UUID id,
      UUID actorId,
      UUID consentId,
      UUID requestId,
      String action,
      String outcome,
      Instant createdAt) {
    public static AuditView of(AuditLog a) {
      return new AuditView(
          a.id, a.actorId, a.consentId, a.requestId, a.action, a.outcome, a.createdAt);
    }
  }
}
