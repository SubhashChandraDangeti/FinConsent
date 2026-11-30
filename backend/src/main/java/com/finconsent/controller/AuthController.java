package com.finconsent.controller;

import com.finconsent.dto.Api;
import com.finconsent.security.CurrentUser;
import com.finconsent.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
  private final AuthService auth;
  private final CurrentUser actor;

  public AuthController(AuthService auth, CurrentUser actor) {
    this.auth = auth;
    this.actor = actor;
  }

  @PostMapping("/register")
  @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
  public Api.UserView register(@Valid @RequestBody Api.Register in) {
    return auth.register(in);
  }

  @PostMapping("/login")
  public Api.Token login(@Valid @RequestBody Api.Login in) {
    return auth.login(in);
  }

  @GetMapping("/me")
  public Api.UserView me() {
    return Api.UserView.of(actor.get());
  }
}
