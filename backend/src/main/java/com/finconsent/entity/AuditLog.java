package com.finconsent.entity;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
public class AuditLog {
  @Id public UUID id = UUID.randomUUID();

  @Column(nullable = false)
  public Instant createdAt = Instant.now();

  public UUID actorId;
  public UUID consentId;
  public UUID requestId;

  @Column(nullable = false)
  public String action;

  @Column(nullable = false)
  public String outcome;

  public AuditLog() {}
}
