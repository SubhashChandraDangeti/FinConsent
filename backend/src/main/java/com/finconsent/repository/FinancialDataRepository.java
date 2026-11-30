package com.finconsent.repository;

import com.finconsent.entity.FinancialData;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface FinancialDataRepository extends JpaRepository<FinancialData, UUID> {
  java.util.Optional<FinancialData> findByRequestId(UUID requestId);
}
