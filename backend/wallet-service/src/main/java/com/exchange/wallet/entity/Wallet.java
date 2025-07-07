package com.exchange.wallet.entity;

import com.exchange.common.entity.BaseEntity;
import com.exchange.common.enums.WalletType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "wallets", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "currency_id", "wallet_type"})
})
@Getter
@Setter
public class Wallet extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", nullable = false)
    private Currency currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "wallet_type", nullable = false)
    private WalletType walletType = WalletType.SPOT;

    @Column(precision = 32, scale = 18, nullable = false)
    private BigDecimal balance = BigDecimal.ZERO;

    @Column(name = "frozen_balance", precision = 32, scale = 18, nullable = false)
    private BigDecimal frozenBalance = BigDecimal.ZERO;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    public BigDecimal getAvailableBalance() {
        return balance.subtract(frozenBalance);
    }
}
