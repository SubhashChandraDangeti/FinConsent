package com.finconsent.service;

import com.finconsent.entity.AuditLog;
import com.finconsent.repository.AuditLogRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
  private final AuditLogRepository logs;

  public AuditService(AuditLogRepository logs) {
    this.logs = logs;
  }

  public void record(UUID actor, UUID consent, UUID request, String action, String outcome) {
    AuditLog a = new AuditLog();
    a.actorId = actor;
    a.consentId = consent;
    a.requestId = request;
    a.action = action;
    a.outcome = outcome;
    logs.save(a);
    org.slf4j.LoggerFactory.getLogger(AuditService.class)
        .info(
            "event={} outcome={} actor={} consent={} request={}",
            action,
            outcome,
            actor,
            consent,
            request);
  }
}
