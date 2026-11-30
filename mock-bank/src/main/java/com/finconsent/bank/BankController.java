package com.finconsent.bank;

import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/bank/requests")
public class BankController {
  private final BankStore store;
  private final BankWorker worker;
  private final String token;

  public BankController(
      BankStore store, BankWorker worker, @Value("${app.bank-token}") String token) {
    this.store = store;
    this.worker = worker;
    this.token = token;
    if (token.length() < 32)
      throw new IllegalArgumentException("BANK_TOKEN must be at least 32 characters");
  }

  private void authenticate(String supplied) {
    if (supplied == null
        || !MessageDigest.isEqual(
            token.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8)))
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
  }

  @PostMapping
  public ResponseEntity<?> submit(
      @RequestHeader(value = "X-Bank-Token", required = false) String supplied,
      @Valid @RequestBody BankModels.Request request)
      throws InterruptedException {
    authenticate(supplied);
    if (request.fromDate().isAfter(request.toDate())
        || request.toDate().isAfter(java.time.LocalDate.now()))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    if (request.simulation() == BankModels.Simulation.UNAVAILABLE)
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Simulated bank outage");
    if (request.simulation() == BankModels.Simulation.TIMEOUT) {
      Thread.sleep(7000);
      throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Simulated timeout");
    }
    BankModels.Request existing = store.requests.putIfAbsent(request.requestId(), request);
    if (existing != null && !existing.equals(request))
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Request ID payload mismatch");
    if (existing == null) {
      try {
        worker.process(request);
      } catch (org.springframework.core.task.TaskRejectedException ex) {
        store.requests.remove(request.requestId(), request);
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Bank queue full");
      }
    }
    return ResponseEntity.accepted()
        .body(Map.of("requestId", request.requestId(), "status", "PROCESSING"));
  }

  @GetMapping("/{id}/data")
  public BankModels.Data data(
      @RequestHeader(value = "X-Bank-Token", required = false) String supplied,
      @PathVariable UUID id) {
    authenticate(supplied);
    var result = store.results.get(id);
    if (result == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return result;
  }
}
