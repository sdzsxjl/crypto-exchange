package com.exchange.user.entity;

import com.exchange.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "user_kyc_documents")
@Getter
@Setter
public class UserKycDocument extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false)
    private DocType docType;

    @Column(name = "doc_front_url", length = 500)
    private String docFrontUrl;

    @Column(name = "doc_back_url", length = 500)
    private String docBackUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VerificationStatus status = VerificationStatus.PENDING;

    @Column(name = "reviewer_id")
    private Long reviewerId;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    public enum DocType {
        ID_CARD, PASSPORT, DRIVERS_LICENSE, SELFIE, ADDRESS_PROOF
    }

    public enum VerificationStatus {
        PENDING, APPROVED, REJECTED
    }
}
