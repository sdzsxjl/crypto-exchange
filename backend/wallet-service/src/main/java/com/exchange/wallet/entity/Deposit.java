package com.exchange.wallet.entity;

import com.exchange.common.entity.BaseEntity;
import com.exchange.common.enums.TransactionStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "deposits")
@Getter
@Setter
public class Deposit extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", nullable = false)
    private Currency currency;

    @Column(name = "tx_hash", unique = true, length = 200)
    private String txHash;

    @Column(name = "from_address", length = 100)
    private String fromAddress;

    @Column(name = "to_address", length = 100)
    private String toAddress;

    @Column(precision = 32, scale = 18)
    private BigDecimal amount;

    @Column(precision = 32, scale = 18)
    private BigDecimal fee;

    private int confirmations = 0;

    @Column(name = "required_confirm")
    private int requiredConfirm = 2;

    @Enumerated(EnumType.STRING)
    private TransactionStatus status = TransactionStatus.PENDING;

    @Column(name = "block_height")
    private Long blockHeight;

    @Column(name = "block_hash", length = 200)
    private String blockHash;

    @Column(name = "credited_at")
    private Instant creditedAt;
}
