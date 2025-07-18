package com.exchange.contract.entity;

import com.exchange.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Perpetual swap contract definition.
 * Example: BTCUSDT_PERP — perpetual swap with USDT margin.
 */
@Entity
@Table(name = "contracts")
@Getter
@Setter
public class Contract extends BaseEntity {

    @Column(unique = true, nullable = false, length = 30)
    private String symbol;                    // BTCUSDT_PERP

    @Column(length = 20)
    private String underlying;                // BTC

    @Column(name = "quote_asset", length = 20)
    private String quoteAsset;                // USDT

    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type")
    private ContractType contractType = ContractType.PERPETUAL;

    @Column(name = "max_leverage")
    private int maxLeverage = 125;

    @Column(name = "min_notional", precision = 32, scale = 18)
    private BigDecimal minNotional = new BigDecimal("5");

    @Column(name = "tick_size", precision = 32, scale = 18)
    private BigDecimal tickSize = new BigDecimal("0.01");

    @Column(name = "lot_size", precision = 32, scale = 18)
    private BigDecimal lotSize = new BigDecimal("0.001");

    @Column(name = "funding_rate", precision = 12, scale = 8)
    private BigDecimal fundingRate = BigDecimal.ZERO;

    @Column(name = "funding_interval")
    private int fundingInterval = 8;          // hours

    @Column(name = "maintenance_margin_ratio", precision = 6, scale = 4)
    private BigDecimal maintenanceMarginRatio = new BigDecimal("0.005"); // 0.5%

    @Column(name = "maker_fee_rate", precision = 8, scale = 6)
    private BigDecimal makerFeeRate = new BigDecimal("0.0002");

    @Column(name = "taker_fee_rate", precision = 8, scale = 6)
    private BigDecimal takerFeeRate = new BigDecimal("0.0005");

    @Enumerated(EnumType.STRING)
    private ContractStatus status = ContractStatus.ACTIVE;

    public enum ContractType { PERPETUAL, DELIVERY }
    public enum ContractStatus { ACTIVE, SETTLING, EXPIRED }
}
