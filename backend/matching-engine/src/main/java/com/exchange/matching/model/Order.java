package com.exchange.matching.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Order {

    private String orderId;
    private Long userId;
    private long pairId;
    private String symbol;
    private OrderSide side;
    private OrderType type;
    private BigDecimal price;
    private BigDecimal stopPrice;
    private BigDecimal originalQty;
    private BigDecimal remainingQty;
    private BigDecimal executedQty;
    private BigDecimal executedQuote;
    private OrderStatus status;
    private TimeInForce timeInForce;
    private Instant createdAt;

    // ── Fixed-point (long) fields for high-perf matching ──
    // Not included in Builder — set via initFixedPoint() or direct setter
    private long priceLong;
    private long originalQtyLong;
    private long remainingQtyLong;
    private long executedQtyLong;
    private long executedQuoteLong;

    public boolean isFilled() {
        // Use fixed-point when available, fall back to BigDecimal
        if (originalQtyLong > 0) {
            return remainingQtyLong == 0;
        }
        return remainingQty.compareTo(BigDecimal.ZERO) == 0;
    }

    /** Convert BigDecimal price/qty to fixed-point longs. */
    public void initFixedPoint(long priceScale, long qtyScale) {
        if (price != null) {
            this.priceLong = price.multiply(BigDecimal.valueOf(priceScale)).longValue();
        }
        if (originalQty != null) {
            this.originalQtyLong = originalQty.multiply(BigDecimal.valueOf(qtyScale)).longValue();
            this.remainingQtyLong = this.originalQtyLong;
        }
    }

    public boolean isBuy()  { return side == OrderSide.BUY; }
    public boolean isSell() { return side == OrderSide.SELL; }
    public boolean isLimit() { return type == OrderType.LIMIT; }
    public boolean isMarket() { return type == OrderType.MARKET; }

    public enum OrderSide { BUY, SELL }
    public enum OrderType { LIMIT, MARKET, STOP_LIMIT, STOP_MARKET, OCO }
    public enum OrderStatus { NEW, PARTIALLY_FILLED, FILLED, CANCELED, EXPIRED, REJECTED }
    public enum TimeInForce { GTC, IOC, FOK }
}
