package com.finconsent.config;

import com.finconsent.entity.*;
import com.finconsent.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.seed-demo", havingValue = "true")
public class DemoSeed implements CommandLineRunner {
  private final UserRepository users;
  private final PasswordEncoder encoder;
  private final String password;

  public DemoSeed(
      UserRepository users,
      PasswordEncoder encoder,
      @Value("${app.demo-password}") String password) {
    this.users = users;
    this.encoder = encoder;
    this.password = password;
  }

  public void run(String... args) {
    if (password.length() < 10 || password.getBytes(StandardCharsets.UTF_8).length > 72)
      throw new IllegalArgumentException("DEMO_PASSWORD needs at least 10 characters and at most 72 UTF-8 bytes");
    seed("customer@finconsent.demo", "Aarav Sharma", Role.CUSTOMER);
    seed("lender@finconsent.demo", "Northstar Lending", Role.LENDER);
    seed("admin@finconsent.demo", "Demo Administrator", Role.ADMIN);
    seed("other-lender@finconsent.demo", "Other Lending", Role.LENDER);
  }

  private void seed(String email, String name, Role role) {
    if (users.findByEmail(email).isEmpty()) {
      User u = new User();
      u.email = email;
      u.name = name;
      u.role = role;
      u.passwordHash = encoder.encode(password);
      users.save(u);
    }
  }
}
