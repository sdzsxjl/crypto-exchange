package com.exchange.contract.dto;

import com.exchange.common.enums.OrderSide;
import com.exchange.common.enums.OrderType;
import com.exchange.common.enums.TimeInForce;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class PlaceContractOrderRequest {

    @NotBlank
    private String symbol;

    @NotNull
    private OrderSide side;

    @NotNull
    private OrderType type;

    private BigDecimal price;

    @Positive
    @NotNull
    private BigDecimal qty;

    private int leverage = 1;

    private boolean reduceOnly;

    private TimeInForce timeInForce = TimeInForce.GTC;
}
