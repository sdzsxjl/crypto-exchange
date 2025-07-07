package com.exchange.wallet.entity;

import com.exchange.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "deposit_addresses", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"user_id", "currency_id"})
})
@Getter
@Setter
public class DepositAddress extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", nullable = false)
    private Currency currency;

    @Column(length = 100)
    private String address;

    @Column(name = "derivation_path", length = 50)
    private String derivationPath;
}
