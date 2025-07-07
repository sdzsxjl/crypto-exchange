package com.exchange.wallet.entity;

import com.exchange.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "currencies")
@Getter
@Setter
public class Currency extends BaseEntity {

    @Column(unique = true, nullable = false, length = 20)
    private String symbol;

    @Column(name = "full_name", length = 100)
    private String fullName;

    @Column(length = 50)
    private String chain;

    @Column(name = "contract_addr", length = 42)
    private String contractAddr;

    private int decimals = 18;

    @Column(name = "min_withdraw", precision = 32, scale = 18)
    private BigDecimal minWithdraw;

    @Column(name = "withdraw_fee", precision = 32, scale = 18)
    private BigDecimal withdrawFee;

    @Enumerated(EnumType.STRING)
    private CurrencyStatus status = CurrencyStatus.ACTIVE;

    @Column(name = "deposit_confirm")
    private int depositConfirm = 2;

    public enum CurrencyStatus {
        ACTIVE, INACTIVE, DEPRECATED
    }
}
