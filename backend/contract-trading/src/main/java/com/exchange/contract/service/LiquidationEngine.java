package com.exchange.contract.service;

import com.exchange.contract.entity.ContractPosition;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Liquidation engine for perpetual swaps.
 *
 * Monitors positions and triggers liquidation when margin ratio falls
 * below maintenance margin requirement.
 *
 * Liquidation price formula:
 *   LONG:  EntryPrice * (1 - margin/qty + MMR)
 *   SHORT: EntryPrice * (1 + margin/qty - MMR)
 *   where MMR = maintenance_margin_ratio
 *
 * Risk calculation:
 *   Margin Ratio = margin / (qty * markPrice / leverage)
 *   If Margin Ratio < MMR → position gets liquidated
 */
@Slf4j
@Component
public class LiquidationEngine {

    private static final BigDecimal LIQUIDATION_THRESHOLD = new BigDecimal("0.005"); // 0.5%

    /**
     * Check if a position should be liquidated at the current mark price.
     */
    public LiquidationResult checkPosition(ContractPosition position, BigDecimal markPrice) {
        if (position.getQty() == null || position.getMargin() == null
                || position.getQty().compareTo(BigDecimal.ZERO) == 0) {
            return LiquidationResult.safe(position.getUserId());
        }

        // Calculate maintenance margin required
        BigDecimal positionValue = calculateNotionalValue(position, markPrice);
        BigDecimal mmr = position.getContract() != null
                ? position.getContract().getMaintenanceMarginRatio()
                : LIQUIDATION_THRESHOLD;

        BigDecimal maintenanceMargin = positionValue.multiply(mmr);

        // Calculate current margin ratio
        BigDecimal marginRatio;
        if (positionValue.compareTo(BigDecimal.ZERO) == 0) {
            marginRatio = BigDecimal.ONE;
        } else {
            marginRatio = position.getMargin().divide(positionValue, 4, RoundingMode.HALF_DOWN);
        }

        // Check liquidation condition
        if (marginRatio.compareTo(mmr) < 0) {
            BigDecimal bankruptcyPrice = calculateBankruptcyPrice(position);

            log.warn("LIQUIDATION TRIGGERED: userId={}, position={}, markPrice={}, marginRatio={}, liqPrice={}",
                    position.getUserId(), position.getId(), markPrice, marginRatio,
                    position.getLiquidationPrice());

            return LiquidationResult.liquidate(
                    position.getUserId(),
                    position.getLiquidationPrice(),
                    bankruptcyPrice,
                    position.getMargin()
            );
        }

        // Warning if close to liquidation (within 2x MMR)
        if (marginRatio.compareTo(mmr.multiply(BigDecimal.valueOf(2))) < 0) {
            return LiquidationResult.warning(position.getUserId(), marginRatio);
        }

        return LiquidationResult.safe(position.getUserId());
    }

    /**
     * Calculate the notional value of a position at given mark price.
     * Value = qty * markPrice / leverage (for margin-weighted) or qty * markPrice (full)
     */
    public BigDecimal calculateNotionalValue(ContractPosition position, BigDecimal markPrice) {
        if (position.getQty() == null || markPrice == null) return BigDecimal.ZERO;
        return position.getQty().multiply(markPrice);
    }

    /**
     * Calculate bankruptcy price (price at which margin = 0).
     * LONG:  EntryPrice * (1 - margin/qty)
     * SHORT: EntryPrice * (1 + margin/qty)
     */
    public BigDecimal calculateBankruptcyPrice(ContractPosition position) {
        if (position.getEntryPrice() == null || position.getQty() == null
                || position.getQty().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }

        BigDecimal marginRatio = position.getMargin().divide(position.getQty(), 10, RoundingMode.HALF_DOWN);

        if (position.getSide() == ContractPosition.PositionSide.LONG) {
            return position.getEntryPrice().multiply(BigDecimal.ONE.subtract(marginRatio));
        } else {
            return position.getEntryPrice().multiply(BigDecimal.ONE.add(marginRatio));
        }
    }

    /**
     * Calculate the required initial margin for a new position.
     * Margin = qty * entryPrice / leverage
     */
    public BigDecimal calculateInitialMargin(BigDecimal qty, BigDecimal entryPrice, int leverage) {
        if (qty == null || entryPrice == null || leverage == 0) return BigDecimal.ZERO;
        return qty.multiply(entryPrice)
                .divide(BigDecimal.valueOf(leverage), 4, RoundingMode.HALF_DOWN);
    }

    /**
     * Liquidation result type.
     */
    public enum LiquidationStatus { SAFE, WARNING, LIQUIDATE }

    public static class LiquidationResult {
        private final Long userId;
        private final LiquidationStatus status;
        private final BigDecimal liquidationPrice;
        private final BigDecimal bankruptcyPrice;
        private final BigDecimal marginRatio;
        private final BigDecimal remainingMargin;

        private LiquidationResult(Long userId, LiquidationStatus status,
                                   BigDecimal liquidationPrice, BigDecimal bankruptcyPrice,
                                   BigDecimal marginRatio, BigDecimal remainingMargin) {
            this.userId = userId;
            this.status = status;
            this.liquidationPrice = liquidationPrice;
            this.bankruptcyPrice = bankruptcyPrice;
            this.marginRatio = marginRatio;
            this.remainingMargin = remainingMargin;
        }

        public static LiquidationResult safe(Long userId) {
            return new LiquidationResult(userId, LiquidationStatus.SAFE, null, null, null, null);
        }

        public static LiquidationResult warning(Long userId, BigDecimal marginRatio) {
            return new LiquidationResult(userId, LiquidationStatus.WARNING, null, null, marginRatio, null);
        }

        public static LiquidationResult liquidate(Long userId, BigDecimal liqPrice,
                                                   BigDecimal bankruptcyPrice, BigDecimal remainingMargin) {
            return new LiquidationResult(userId, LiquidationStatus.LIQUIDATE,
                    liqPrice, bankruptcyPrice, null, remainingMargin);
        }

        public boolean shouldLiquidate() { return status == LiquidationStatus.LIQUIDATE; }
        public boolean isWarning() { return status == LiquidationStatus.WARNING; }
        public LiquidationStatus getStatus() { return status; }
        public Long getUserId() { return userId; }
    }
}
