package com.exchange.spot.entity;

import com.exchange.common.entity.BaseEntity;
import com.exchange.common.enums.TradingPairStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "trading_pairs")
@Getter
@Setter
public class TradingPair extends BaseEntity {

    @Column(unique = true, nullable = false, length = 20)
    private String symbol;

    @Column(name = "base_currency_id", nullable = false)
    private Long baseCurrencyId;

    @Column(name = "quote_currency_id", nullable = false)
    private Long quoteCurrencyId;

    @Column(name = "price_precision")
    private int pricePrecision = 2;

    @Column(name = "qty_precision")
    private int qtyPrecision = 5;

    @Column(name = "min_order_qty", precision = 32, scale = 18)
    private BigDecimal minOrderQty;

    @Column(name = "min_order_notional", precision = 32, scale = 18)
    private BigDecimal minOrderNotional;

    @Column(name = "maker_fee_rate", precision = 8, scale = 6)
    private BigDecimal makerFeeRate = new BigDecimal("0.001");

    @Column(name = "taker_fee_rate", precision = 8, scale = 6)
    private BigDecimal takerFeeRate = new BigDecimal("0.001");

    @Enumerated(EnumType.STRING)
    private TradingPairStatus status = TradingPairStatus.ACTIVE;
}
