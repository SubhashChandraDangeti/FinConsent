package com.finconsent.controller;

import com.finconsent.service.WebhookService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/webhooks")
public class WebhookController {
  private final WebhookService service;

  public WebhookController(WebhookService service) {
    this.service = service;
  }

  @PostMapping("/bank")
  public Map<String, String> receive(
      @RequestBody byte[] raw,
      @RequestHeader(value = "X-Bank-Signature", required = false) String signature) {
    return Map.of("result", service.process(raw, signature));
  }
}
