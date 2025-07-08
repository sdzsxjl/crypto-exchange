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
public class Trade {

    private String tradeId;
    private long pairId;
    private String symbol;
    private String makerOrderId;
    private String takerOrderId;
    private Long makerUserId;
    private Long takerUserId;
    private BigDecimal price;
    private BigDecimal qty;
    private BigDecimal quoteAmount;
    private boolean buyerMaker;
    private Instant executedAt;
}
