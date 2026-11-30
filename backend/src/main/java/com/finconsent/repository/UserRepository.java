package com.finconsent.repository;

import com.finconsent.entity.User;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface UserRepository extends JpaRepository<User, UUID> {
  java.util.Optional<User> findByEmail(String email);
}
