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

    public boolean isFilled() {
        return remainingQty.compareTo(BigDecimal.ZERO) == 0;
    }

    public boolean isBuy() {
        return side == OrderSide.BUY;
    }

    public boolean isSell() {
        return side == OrderSide.SELL;
    }

    public boolean isLimit() {
        return type == OrderType.LIMIT;
    }

    public boolean isMarket() {
        return type == OrderType.MARKET;
    }

    public enum OrderSide { BUY, SELL }
    public enum OrderType { LIMIT, MARKET, STOP_LIMIT, STOP_MARKET, OCO }
    public enum OrderStatus { NEW, PARTIALLY_FILLED, FILLED, CANCELED, EXPIRED, REJECTED }
    public enum TimeInForce { GTC, IOC, FOK }
}
