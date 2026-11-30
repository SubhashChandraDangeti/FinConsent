package com.finconsent.controller;

import com.finconsent.dto.Api;
import com.finconsent.security.CurrentUser;
import com.finconsent.service.DataRequestService;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/data-requests")
public class DataRequestController {
  private final DataRequestService service;
  private final CurrentUser actor;

  public DataRequestController(DataRequestService service, CurrentUser actor) {
    this.service = service;
    this.actor = actor;
  }

  @PostMapping
  public ResponseEntity<Api.RequestView> create(
      @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Api.CreateRequest in) {
    var user = actor.get();
    var result = service.create(user, key, in);
    return ResponseEntity.accepted().body(service.dispatch(user, result.id()));
  }

  @PostMapping("/{id}/dispatch")
  public ResponseEntity<Api.RequestView> resume(@PathVariable UUID id) {
    return ResponseEntity.accepted().body(service.dispatch(actor.get(), id));
  }

  @GetMapping
  public List<Api.RequestView> list() {
    return service.list(actor.get());
  }

  @GetMapping("/{id}")
  public Api.RequestView get(@PathVariable UUID id) {
    return service.get(actor.get(), id);
  }

  @GetMapping(value = "/{id}/data", produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<String> data(@PathVariable UUID id) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(service.readData(actor.get(), id));
  }
}
