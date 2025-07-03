package com.exchange.user.entity;

import com.exchange.common.entity.BaseEntity;
import com.exchange.common.enums.KycLevel;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
public class User extends BaseEntity {

    @Column(name = "uid", unique = true, nullable = false, length = 32)
    private String uid;

    @Column(unique = true, length = 255)
    private String email;

    @Column(length = 20)
    private String phone;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Column(name = "google_auth_secret", length = 32)
    private String googleAuthSecret;

    @Column(name = "google_auth_enabled")
    private boolean googleAuthEnabled;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private KycLevel kycLevel = KycLevel.NONE;

    @Column(name = "ref_code", unique = true, length = 16)
    private String refCode;

    @Column(name = "referred_by")
    private Long referredBy;

    @Column(length = 20)
    @Enumerated(EnumType.STRING)
    private UserStatus status = UserStatus.ACTIVE;

    public enum UserStatus {
        ACTIVE, FROZEN, BANNED
    }
}
