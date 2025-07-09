package com.exchange.spot.entity;

import com.exchange.common.entity.BaseEntity;
import com.exchange.common.enums.*;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "orders", indexes = {
        @Index(name = "idx_orders_user_pair_status", columnList = "user_id, pair_id, status"),
        @Index(name = "idx_orders_order_id", columnList = "order_id")
})
@Getter
@Setter
public class SpotOrder extends BaseEntity {

    @Column(name = "order_id", unique = true, nullable = false, length = 64)
    private String orderId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pair_id", nullable = false)
    private TradingPair pair;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderSide side;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false)
    private OrderType orderType;

    @Column(precision = 32, scale = 18)
    private BigDecimal price;

    @Column(name = "stop_price", precision = 32, scale = 18)
    private BigDecimal stopPrice;

    @Column(name = "original_qty", precision = 32, scale = 18)
    private BigDecimal originalQty;

    @Column(name = "executed_qty", precision = 32, scale = 18)
    private BigDecimal executedQty = BigDecimal.ZERO;

    @Column(name = "executed_quote", precision = 32, scale = 18)
    private BigDecimal executedQuote = BigDecimal.ZERO;

    @Column(name = "avg_fill_price", precision = 32, scale = 18)
    private BigDecimal avgFillPrice;

    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.NEW;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_in_force")
    private TimeInForce timeInForce = TimeInForce.GTC;
}
