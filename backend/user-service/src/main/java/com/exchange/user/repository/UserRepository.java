package com.exchange.user.repository;

import com.exchange.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    Optional<User> findByUid(String uid);

    Optional<User> findByRefCode(String refCode);

    boolean existsByEmail(String email);

    boolean existsByRefCode(String refCode);
}
