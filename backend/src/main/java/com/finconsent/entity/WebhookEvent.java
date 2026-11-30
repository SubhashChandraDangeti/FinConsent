package com.finconsent.entity;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity
@Table(name = "webhook_events")
public class WebhookEvent {
  @Id public UUID id = UUID.randomUUID();

  @Column(nullable = false)
  public Instant createdAt = Instant.now();

  @Column(nullable = false, unique = true)
  public UUID eventId;

  @Column(nullable = false)
  public UUID requestId;

  @Column(nullable = false)
  public String eventType;

  public WebhookEvent() {}
}
