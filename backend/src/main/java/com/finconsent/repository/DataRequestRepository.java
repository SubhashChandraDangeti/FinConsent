package com.finconsent.repository;

import com.finconsent.entity.DataRequest;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface DataRequestRepository extends JpaRepository<DataRequest, UUID> {
  interface Location {
    UUID getConsentId();
    UUID getLenderId();
  }

  // Resolve ownership and lock order without loading a potentially stale managed entity.
  @Query("select r.consent.id as consentId, r.lender.id as lenderId from DataRequest r where r.id=:id")
  java.util.Optional<Location> findLocation(UUID id);

  @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from DataRequest r where r.id=:id")
  java.util.Optional<DataRequest> lockById(UUID id);

  java.util.Optional<DataRequest> findByLenderIdAndIdempotencyKey(
      UUID lenderId, String idempotencyKey);

  java.util.List<DataRequest> findByLenderIdOrderByCreatedAtDesc(UUID lenderId);

  java.util.List<DataRequest> findAllByOrderByCreatedAtDesc();
}
