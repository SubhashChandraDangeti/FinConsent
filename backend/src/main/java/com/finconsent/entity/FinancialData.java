package com.finconsent.entity;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "financial_data")
public class FinancialData {
  @Id public UUID id = UUID.randomUUID();

  @Column(nullable = false)
  public Instant createdAt = Instant.now();

  @OneToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "request_id", nullable = false, unique = true)
  public DataRequest request;

  @Column(nullable = false, columnDefinition = "text")
  public String payload;

  public FinancialData() {}
}
