package com.exchange.contract.entity;

import com.exchange.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * User's contract position.
 * Isolated margin: each position has its own margin.
 * Cross margin: positions share margin across the account.
 */
@Entity
@Table(name = "contract_positions")
@Getter
@Setter
public class ContractPosition extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contract_id", nullable = false)
    private Contract contract;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PositionSide side;               // LONG / SHORT

    private int leverage = 1;                // 1x - 125x

    @Column(name = "entry_price", precision = 32, scale = 18)
    private BigDecimal entryPrice;           // average entry price

    @Column(name = "mark_price", precision = 32, scale = 18)
    private BigDecimal markPrice;            // current mark price

    @Column(precision = 32, scale = 18)
    private BigDecimal qty;                  // position quantity

    @Column(precision = 32, scale = 18)
    private BigDecimal margin;               // isolated margin

    @Enumerated(EnumType.STRING)
    @Column(name = "margin_type")
    private MarginType marginType = MarginType.ISOLATED;

    @Column(name = "unrealized_pnl", precision = 32, scale = 18)
    private BigDecimal unrealizedPnl = BigDecimal.ZERO;

    @Column(name = "realized_pnl", precision = 32, scale = 18)
    private BigDecimal realizedPnl = BigDecimal.ZERO;

    @Column(name = "liquidation_price", precision = 32, scale = 18)
    private BigDecimal liquidationPrice;

    @Column(name = "take_profit_price", precision = 32, scale = 18)
    private BigDecimal takeProfitPrice;

    @Column(name = "stop_loss_price", precision = 32, scale = 18)
    private BigDecimal stopLossPrice;

    @Enumerated(EnumType.STRING)
    private PositionStatus status = PositionStatus.OPEN;

    // --- PnL Calculation ---
    public BigDecimal calculateUnrealizedPnl(BigDecimal currentMarkPrice) {
        if (currentMarkPrice == null || entryPrice == null || qty == null) return BigDecimal.ZERO;

        if (side == PositionSide.LONG) {
            return currentMarkPrice.subtract(entryPrice).multiply(qty);
        } else {
            return entryPrice.subtract(currentMarkPrice).multiply(qty);
        }
    }

    /**
     * Calculate PnL percentage relative to margin.
     */
    public BigDecimal calculatePnlPercent(BigDecimal currentMarkPrice) {
        if (margin == null || margin.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        BigDecimal pnl = calculateUnrealizedPnl(currentMarkPrice);
        return pnl.divide(margin, 4, java.math.RoundingMode.HALF_DOWN);
    }

    /**
     * Calculate liquidation price for a LONG position.
     * LiqPrice = EntryPrice * (1 - 1/Leverage + MMR)
     */
    public BigDecimal calculateLiquidationPrice() {
        if (entryPrice == null || leverage == 0) return BigDecimal.ZERO;

        BigDecimal oneOverLeverage = BigDecimal.ONE.divide(
                BigDecimal.valueOf(leverage), 10, java.math.RoundingMode.HALF_DOWN);

        if (side == PositionSide.LONG) {
            return entryPrice.multiply(BigDecimal.ONE.subtract(oneOverLeverage)
                    .add(getMaintenanceMarginRatio()));
        } else {
            return entryPrice.multiply(BigDecimal.ONE.add(oneOverLeverage)
                    .subtract(getMaintenanceMarginRatio()));
        }
    }

    private BigDecimal getMaintenanceMarginRatio() {
        return contract != null && contract.getMaintenanceMarginRatio() != null
                ? contract.getMaintenanceMarginRatio()
                : new BigDecimal("0.005");
    }

    public enum PositionSide { LONG, SHORT }
    public enum MarginType { ISOLATED, CROSS }
    public enum PositionStatus { OPEN, CLOSED, LIQUIDATING }
}
