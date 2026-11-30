package com.finconsent.repository;

import com.finconsent.entity.AuditLog;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
  java.util.List<AuditLog> findTop200ByOrderByCreatedAtDesc();

  @Query(
      "select a from AuditLog a where a.consentId in (select c.id from Consent c where"
          + " c.customer.id=:id) order by a.createdAt desc limit 200")
  java.util.List<AuditLog> forCustomer(UUID id);
}
