package com.exchange.contract.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PositionDto {
    private Long id;
    private String symbol;
    private String side;       // LONG / SHORT
    private int leverage;
    private String entryPrice;
    private String markPrice;
    private String qty;
    private String margin;
    private String marginType; // ISOLATED / CROSS
    private String unrealizedPnl;
    private String pnlPercent;
    private String liquidationPrice;
    private String status;
}
