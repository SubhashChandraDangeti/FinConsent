package com.finconsent.repository;

import com.finconsent.entity.WebhookEvent;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {}
