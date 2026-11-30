package com.finconsent.service;

import com.finconsent.dto.Api;
import com.finconsent.entity.*;
import com.finconsent.exception.ApiException;
import com.finconsent.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
  private final UserRepository users;
  private final PasswordEncoder passwords;
  private final JwtEncoder tokens;

  public AuthService(UserRepository users, PasswordEncoder passwords, JwtEncoder tokens) {
    this.users = users;
    this.passwords = passwords;
    this.tokens = tokens;
  }

  @Transactional
  public Api.UserView register(Api.Register input) {
    if (exceedsBcryptLimit(input.password()))
      throw ApiException.bad("Password must fit within 72 UTF-8 bytes");
    String email = input.email().trim().toLowerCase(Locale.ROOT);
    if (users.findByEmail(email).isPresent())
      throw ApiException.conflict("Email already registered");
    User u = new User();
    u.email = email;
    u.name = input.name().trim();
    u.passwordHash = passwords.encode(input.password());
    u.role = Role.CUSTOMER;
    return Api.UserView.of(users.saveAndFlush(u));
  }

  public Api.Token login(Api.Login input) {
    User u =
        users
            .findByEmail(input.email().trim().toLowerCase(Locale.ROOT))
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));
    if (exceedsBcryptLimit(input.password()) || !passwords.matches(input.password(), u.passwordHash))
      throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer("finconsent")
            .subject(u.id.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(3600))
            .claim("role", u.role.name())
            .build();
    String token =
        tokens
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    return new Api.Token(token, Api.UserView.of(u));
  }

  private boolean exceedsBcryptLimit(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length > 72;
  }
}
