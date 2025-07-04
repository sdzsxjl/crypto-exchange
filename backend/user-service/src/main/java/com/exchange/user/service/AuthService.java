package com.exchange.user.service;

import com.exchange.common.enums.KycLevel;
import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import com.exchange.user.dto.*;
import com.exchange.user.entity.User;
import com.exchange.user.entity.UserSession;
import com.exchange.user.repository.UserRepository;
import com.exchange.user.repository.UserSessionRepository;
import com.exchange.user.security.JwtTokenProvider;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final UserSessionRepository sessionRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final TwoFactorAuthService twoFactorAuthService;

    @Transactional
    public LoginResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BusinessException(ErrorCode.USER_ALREADY_EXISTS);
        }

        User user = new User();
        user.setUid(generateUid());
        user.setEmail(request.getEmail());
        user.setPhone(request.getPhone());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRefCode(generateRefCode(user.getUid()));

        // Handle referral
        if (request.getRefCode() != null && !request.getRefCode().isBlank()) {
            User referrer = userRepository.findByRefCode(request.getRefCode())
                    .orElse(null);
            if (referrer != null) {
                user.setReferredBy(referrer.getId());
            }
        }

        userRepository.save(user);
        log.info("User registered: {}", user.getEmail());

        return generateTokens(user);
    }

    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        // Check 2FA
        if (user.isGoogleAuthEnabled()) {
            if (request.getTwoFactorCode() == null || request.getTwoFactorCode().isBlank()) {
                throw new BusinessException(20014, "2FA code required");
            }
            if (!twoFactorAuthService.verifyCode(user.getGoogleAuthSecret(), request.getTwoFactorCode())) {
                throw new BusinessException(ErrorCode.INVALID_2FA_CODE);
            }
        }

        // Check account status
        switch (user.getStatus()) {
            case FROZEN:
                throw new BusinessException(20015, "Account is frozen");
            case BANNED:
                throw new BusinessException(20016, "Account is banned");
        }

        return generateTokens(user);
    }

    public LoginResponse refreshAccessToken(String refreshToken) {
        if (!jwtTokenProvider.validateRefreshToken(refreshToken)) {
            throw new BusinessException(ErrorCode.AUTH_REQUIRED, "Invalid or expired refresh token");
        }

        Long userId = jwtTokenProvider.getUserIdFromRefreshToken(refreshToken);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_REQUIRED));

        return generateTokens(user);
    }

    public UserInfo getCurrentUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_REQUIRED));

        return mapToUserInfo(user);
    }

    @Transactional
    public void logout(Long userId, String accessToken) {
        String tokenHash = sha256(accessToken);
        sessionRepository.findByTokenHash(tokenHash)
                .ifPresent(session -> sessionRepository.delete(session));
    }

    private LoginResponse generateTokens(User user) {
        String accessToken = jwtTokenProvider.generateAccessToken(user.getId(), user.getUid(), user.getEmail());
        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId());

        // Store session
        UserSession session = new UserSession();
        session.setUser(user);
        session.setTokenHash(sha256(accessToken));
        session.setRefreshTokenHash(sha256(refreshToken));
        session.setExpiresAt(Instant.now().plusMillis(604800000)); // 7 days
        sessionRepository.save(session);

        return LoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(1800) // 30 minutes in seconds
                .user(mapToUserInfo(user))
                .build();
    }

    private UserInfo mapToUserInfo(User user) {
        return UserInfo.builder()
                .id(user.getId())
                .uid(user.getUid())
                .email(user.getEmail())
                .phone(user.getPhone())
                .kycLevel(user.getKycLevel())
                .googleAuthEnabled(user.isGoogleAuthEnabled())
                .refCode(user.getRefCode())
                .build();
    }

    private String generateUid() {
        return "u_" + System.currentTimeMillis() + randomSuffix(8);
    }

    private String generateRefCode(String uid) {
        return uid.substring(2, 10).toUpperCase() + randomSuffix(4);
    }

    private String randomSuffix(int length) {
        String hex = Long.toHexString(Double.doubleToLongBits(Math.random()));
        while (hex.length() < length) {
            hex += Long.toHexString(Double.doubleToLongBits(Math.random()));
        }
        return hex.substring(0, length);
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}
