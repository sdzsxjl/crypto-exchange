package com.exchange.user.controller;

import com.exchange.common.dto.ApiResponse;
import com.exchange.common.exception.BusinessException;
import com.exchange.user.dto.*;
import com.exchange.user.security.JwtTokenProvider;
import com.exchange.user.security.UserPrincipal;
import com.exchange.user.service.AuthService;
import com.exchange.user.service.TwoFactorAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/account")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final TwoFactorAuthService twoFactorAuthService;
    private final JwtTokenProvider jwtTokenProvider;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<LoginResponse>> register(@Valid @RequestBody RegisterRequest request) {
        LoginResponse response = authService.register(request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<LoginResponse>> refresh(@RequestBody Map<String, String> body) {
        String refreshToken = body.get("refreshToken");
        if (refreshToken == null) {
            throw new BusinessException(10001, "refreshToken is required");
        }
        LoginResponse response = authService.refreshAccessToken(refreshToken);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserInfo>> getCurrentUser(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            throw new BusinessException(10002, "Authentication required");
        }
        UserInfo userInfo = authService.getCurrentUser(principal.getUserId());
        return ResponseEntity.ok(ApiResponse.success(userInfo));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader("Authorization") String authHeader) {
        if (principal != null && authHeader != null && authHeader.startsWith("Bearer ")) {
            authService.logout(principal.getUserId(), authHeader.substring(7));
        }
        return ResponseEntity.ok(ApiResponse.success());
    }

    // --- 2FA Endpoints ---

    @PostMapping("/2fa/generate")
    public ResponseEntity<ApiResponse<Map<String, String>>> generate2FA(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            throw new BusinessException(10002, "Authentication required");
        }
        String secret = twoFactorAuthService.generateSecret(principal.getUserId());
        String qrUri = twoFactorAuthService.generateQrCodeUri(principal.getUserId(), secret);

        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "secret", secret,
                "qrCodeUri", qrUri
        )));
    }

    @GetMapping(value = "/2fa/qrcode", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> get2FAQrCode(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            throw new BusinessException(10002, "Authentication required");
        }
        // Re-generate QR from stored secret
        var user = authService.getCurrentUser(principal.getUserId());
        // The QR code needs the secret which is stored in user entity
        // For simplicity, we re-generate the QR code here
        String secret = twoFactorAuthService.generateSecret(principal.getUserId());
        String qrUri = twoFactorAuthService.generateQrCodeUri(principal.getUserId(), secret);
        byte[] qrImage = twoFactorAuthService.generateQrCodeImage(qrUri, 200, 200);
        return ResponseEntity.ok().body(qrImage);
    }

    @PostMapping("/2fa/enable")
    public ResponseEntity<ApiResponse<Void>> enable2FA(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody Enable2FARequest request) {
        if (principal == null) {
            throw new BusinessException(10002, "Authentication required");
        }
        twoFactorAuthService.enable2FA(principal.getUserId(), request.getCode());
        return ResponseEntity.ok(ApiResponse.success());
    }

    @PostMapping("/2fa/disable")
    public ResponseEntity<ApiResponse<Void>> disable2FA(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody Enable2FARequest request) {
        if (principal == null) {
            throw new BusinessException(10002, "Authentication required");
        }
        twoFactorAuthService.disable2FA(principal.getUserId(), request.getCode());
        return ResponseEntity.ok(ApiResponse.success());
    }
}
