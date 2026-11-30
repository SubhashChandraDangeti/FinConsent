package com.finconsent.repository;

import com.finconsent.entity.Consent;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface ConsentRepository extends JpaRepository<Consent, UUID> {
  @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Consent c where c.id=:id")
  java.util.Optional<Consent> lockById(UUID id);

  @Query("select c.id from Consent c where c.customer.id=:id or c.lender.id=:id order by c.id")
  java.util.List<UUID> visibleIds(UUID id);

  @Query("select c.id from Consent c order by c.id")
  java.util.List<UUID> allIds();
}
