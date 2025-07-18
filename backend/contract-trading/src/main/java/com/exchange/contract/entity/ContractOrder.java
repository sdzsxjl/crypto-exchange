package com.exchange.contract.entity;

import com.exchange.common.entity.BaseEntity;
import com.exchange.common.enums.OrderSide;
import com.exchange.common.enums.OrderStatus;
import com.exchange.common.enums.OrderType;
import com.exchange.common.enums.TimeInForce;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "contract_orders")
@Getter
@Setter
public class ContractOrder extends BaseEntity {

    @Column(name = "order_id", unique = true, nullable = false, length = 64)
    private String orderId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contract_id", nullable = false)
    private Contract contract;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderSide side;

    @Column(name = "position_side")
    @Enumerated(EnumType.STRING)
    private PositionEffect positionEffect = PositionEffect.OPEN; // OPEN or CLOSE

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false)
    private OrderType orderType;

    @Column(precision = 32, scale = 18)
    private BigDecimal price;

    @Column(precision = 32, scale = 18)
    private BigDecimal qty;

    @Column(name = "executed_qty", precision = 32, scale = 18)
    private BigDecimal executedQty = BigDecimal.ZERO;

    @Column(name = "avg_fill_price", precision = 32, scale = 18)
    private BigDecimal avgFillPrice;

    private int leverage = 1;

    @Column(name = "reduce_only")
    private boolean reduceOnly;

    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.NEW;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_in_force")
    private TimeInForce timeInForce = TimeInForce.GTC;

    public enum PositionEffect { OPEN, CLOSE }
}
