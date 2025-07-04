package com.exchange.user.service;

import com.exchange.common.exception.BusinessException;
import com.exchange.common.exception.ErrorCode;
import com.exchange.user.entity.User;
import com.exchange.user.repository.UserRepository;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.binary.Base32;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class TwoFactorAuthService {

    private static final String ISSUER = "CryptoExchange";
    private static final int SECRET_SIZE = 20;
    private static final int CODE_EXPIRY_SECONDS = 30;

    private final UserRepository userRepository;

    @Transactional
    public String generateSecret(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        SecureRandom random = new SecureRandom();
        byte[] bytes = new byte[SECRET_SIZE];
        random.nextBytes(bytes);
        Base32 base32 = new Base32();
        String secret = base32.encodeAsString(bytes).replace("=", "");

        user.setGoogleAuthSecret(secret);
        userRepository.save(user);

        return secret;
    }

    public String generateQrCodeUri(Long userId, String secret) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        return String.format("otpauth://totp/%s:%s?secret=%s&issuer=%s&algorithm=SHA1&digits=6&period=%d",
                ISSUER, user.getEmail(), secret, ISSUER, CODE_EXPIRY_SECONDS);
    }

    public byte[] generateQrCodeImage(String qrCodeUri, int width, int height) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(qrCodeUri, BarcodeFormat.QR_CODE, width, height);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate QR code", e);
        }
    }

    @Transactional
    public void enable2FA(Long userId, String code) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        if (user.getGoogleAuthSecret() == null) {
            throw new BusinessException(20017, "2FA secret not generated. Generate secret first.");
        }

        if (!verifyCode(user.getGoogleAuthSecret(), code)) {
            throw new BusinessException(ErrorCode.INVALID_2FA_CODE);
        }

        user.setGoogleAuthEnabled(true);
        userRepository.save(user);
        log.info("2FA enabled for user: {}", user.getEmail());
    }

    @Transactional
    public void disable2FA(Long userId, String code) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        if (!verifyCode(user.getGoogleAuthSecret(), code)) {
            throw new BusinessException(ErrorCode.INVALID_2FA_CODE);
        }

        user.setGoogleAuthEnabled(false);
        user.setGoogleAuthSecret(null);
        userRepository.save(user);
    }

    /**
     * Verify TOTP code per RFC 6238.
     */
    public boolean verifyCode(String secret, String code) {
        try {
            Base32 base32 = new Base32();
            byte[] key = base32.decode(secret);

            long timeIndex = Instant.now().getEpochSecond() / CODE_EXPIRY_SECONDS;

            // Check current and previous window
            return checkCode(key, timeIndex, code)
                    || checkCode(key, timeIndex - 1, code);
        } catch (Exception e) {
            log.error("Failed to verify 2FA code", e);
            return false;
        }
    }

    private boolean checkCode(byte[] key, long timeIndex, String code) throws Exception {
        byte[] data = ByteBuffer.allocate(8).putLong(timeIndex).array();

        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(key, "HmacSHA1"));
        byte[] hash = mac.doFinal(data);

        int offset = hash[hash.length - 1] & 0x0F;
        int binary = ((hash[offset] & 0x7F) << 24)
                | ((hash[offset + 1] & 0xFF) << 16)
                | ((hash[offset + 2] & 0xFF) << 8)
                | (hash[offset + 3] & 0xFF);

        int otp = binary % 1_000_000;
        String expectedCode = String.format("%06d", otp);

        return expectedCode.equals(code);
    }
}
