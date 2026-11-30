package com.finconsent.entity;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "financial_data_requests")
public class DataRequest {
  @Id public UUID id = UUID.randomUUID();

  @Column(nullable = false)
  public Instant createdAt = Instant.now();

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "consent_id", nullable = false)
  public Consent consent;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "lender_id", nullable = false)
  public User lender;

  @Column(nullable = false)
  public String idempotencyKey;

  @Column(nullable = false)
  public String payloadHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  public Scope scope;

  @Column(nullable = false)
  public LocalDate fromDate;

  @Column(nullable = false)
  public LocalDate toDate;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  public Simulation simulation;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  public RequestStatus status;

  public String failureReason;

  public DataRequest() {}

  public UUID getId() {
    return id;
  }

  public Consent getConsent() {
    return consent;
  }

  public User getLender() {
    return lender;
  }
}
