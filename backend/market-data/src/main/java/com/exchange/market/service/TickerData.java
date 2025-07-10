package com.exchange.market.service;

import lombok.Data;

@Data
public class TickerData {
    private String symbol;
    private String lastPrice = "0";
    private String openPrice = "0";
    private String high24h = "0";
    private String low24h = "0";
    private String volume24h = "0";
    private String priceChange = "0";
    private String priceChangePercent = "0";

    public static TickerData empty(String symbol) {
        TickerData t = new TickerData();
        t.setSymbol(symbol);
        return t;
    }
}
