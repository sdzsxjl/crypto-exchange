package com.exchange.wallet.entity;

import com.exchange.common.entity.BaseEntity;
import com.exchange.common.enums.TransactionStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "withdrawals")
@Getter
@Setter
public class Withdrawal extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", nullable = false)
    private Currency currency;

    @Column(name = "request_id", unique = true, length = 64)
    private String requestId;

    @Column(name = "to_address", length = 100)
    private String toAddress;

    @Column(precision = 32, scale = 18)
    private BigDecimal amount;

    @Column(precision = 32, scale = 18)
    private BigDecimal fee;

    @Column(name = "actual_amount", precision = 32, scale = 18)
    private BigDecimal actualAmount;

    @Column(name = "tx_hash", length = 200)
    private String txHash;

    @Enumerated(EnumType.STRING)
    private TransactionStatus status = TransactionStatus.PENDING;

    @Column(name = "risk_score")
    private int riskScore;

    @Column(name = "approver_id")
    private Long approverId;

    @Column(length = 200)
    private String memo;
}
