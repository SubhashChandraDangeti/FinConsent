package com.finconsent.controller;

import com.finconsent.dto.Api;
import com.finconsent.entity.ConsentStatus;
import com.finconsent.security.CurrentUser;
import com.finconsent.service.ConsentService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/consents")
public class ConsentController {
  private final ConsentService service;
  private final CurrentUser actor;

  public ConsentController(ConsentService service, CurrentUser actor) {
    this.service = service;
    this.actor = actor;
  }

  @PostMapping
  @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
  public Api.ConsentView create(@Valid @RequestBody Api.CreateConsent in) {
    return service.create(actor.get(), in);
  }

  @GetMapping
  public List<Api.ConsentView> list() {
    return service.list(actor.get());
  }

  @GetMapping("/{id}")
  public Api.ConsentView get(@PathVariable UUID id) {
    return service.get(actor.get(), id);
  }

  @PostMapping("/{id}/approve")
  public Api.ConsentView approve(@PathVariable UUID id) {
    return service.transition(actor.get(), id, ConsentStatus.ACTIVE);
  }

  @PostMapping("/{id}/reject")
  public Api.ConsentView reject(@PathVariable UUID id) {
    return service.transition(actor.get(), id, ConsentStatus.REJECTED);
  }

  @PostMapping("/{id}/revoke")
  public Api.ConsentView revoke(@PathVariable UUID id) {
    return service.transition(actor.get(), id, ConsentStatus.REVOKED);
  }
}
