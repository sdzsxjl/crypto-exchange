package com.exchange.market.service;

import lombok.Data;

@Data
public class KlineData {
    private long openTime;
    private long closeTime;
    private String open;
    private String high;
    private String low;
    private String close;
    private String volume;
}
