package com.finconsent.entity;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "consents")
public class Consent {
  @Id public UUID id = UUID.randomUUID();

  @Column(nullable = false)
  public Instant createdAt = Instant.now();

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "customer_id", nullable = false)
  public User customer;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "lender_id", nullable = false)
  public User lender;

  @Column(nullable = false)
  public String purpose;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  public Scope scope;

  @Column(nullable = false)
  public LocalDate fromDate;

  @Column(nullable = false)
  public LocalDate toDate;

  @Column(nullable = false)
  public Instant expiresAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  public ConsentStatus status;

  public Consent() {}

  public UUID getId() {
    return id;
  }

  public User getCustomer() {
    return customer;
  }

  public User getLender() {
    return lender;
  }
}
