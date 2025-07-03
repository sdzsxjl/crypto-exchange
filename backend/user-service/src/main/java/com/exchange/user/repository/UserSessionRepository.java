package com.exchange.user.repository;

import com.exchange.user.entity.UserSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserSessionRepository extends JpaRepository<UserSession, Long> {

    Optional<UserSession> findByTokenHash(String tokenHash);

    Optional<UserSession> findByRefreshTokenHash(String refreshTokenHash);

    void deleteByUserId(Long userId);
}
