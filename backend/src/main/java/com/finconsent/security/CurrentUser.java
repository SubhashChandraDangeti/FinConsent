package com.finconsent.security;

import com.finconsent.entity.User;
import com.finconsent.exception.ApiException;
import com.finconsent.repository.UserRepository;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentUser {
  private final UserRepository users;

  public CurrentUser(UserRepository users) {
    this.users = users;
  }

  public User get() {
    return users
        .findById(UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName()))
        .orElseThrow(ApiException::forbidden);
  }
}
