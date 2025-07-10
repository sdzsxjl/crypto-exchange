package com.exchange.market.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Market data service for real-time ticker, kline, and depth data.
 * In production, this consumes Kafka trade events and aggregates OHLCV candles.
 */
@Slf4j
@Service
public class MarketDataService {

    private final ConcurrentHashMap<String, TickerData> tickers = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Map<String, List<KlineData>>> klines = new ConcurrentHashMap<>();

    public TickerData getTicker(String symbol) {
        return tickers.getOrDefault(symbol, TickerData.empty(symbol));
    }

    public List<TickerData> getAllTickers() {
        return new ArrayList<>(tickers.values());
    }

    public void updateTicker(String symbol, BigDecimal lastPrice, BigDecimal volume) {
        tickers.compute(symbol, (k, v) -> {
            TickerData t = v != null ? v : new TickerData();
            t.setSymbol(symbol);
            if (lastPrice != null) {
                t.setLastPrice(lastPrice.toPlainString());
                BigDecimal prevHigh = t.getHigh24h() != null ? new BigDecimal(t.getHigh24h()) : null;
                BigDecimal prevLow = t.getLow24h() != null ? new BigDecimal(t.getLow24h()) : null;
                if (prevHigh == null || lastPrice.compareTo(prevHigh) > 0) {
                    t.setHigh24h(lastPrice.toPlainString());
                }
                if (prevLow == null || lastPrice.compareTo(prevLow) < 0) {
                    t.setLow24h(lastPrice.toPlainString());
                }
                if (t.getOpenPrice() == null || "0".equals(t.getOpenPrice())) {
                    t.setOpenPrice(lastPrice.toPlainString());
                }
            }
            BigDecimal prevVol = new BigDecimal(t.getVolume24h());
            t.setVolume24h(prevVol.add(volume).toPlainString());
            return t;
        });
    }

    public void onTrade(String symbol, BigDecimal price, BigDecimal qty, Instant timestamp) {
        updateTicker(symbol, price, qty);
        updateKline(symbol, price, qty, timestamp);
    }

    private void updateKline(String symbol, BigDecimal price, BigDecimal qty, Instant timestamp) {
        for (String interval : List.of("1m", "5m", "15m", "1h", "4h", "1d")) {
            long intervalMs = getIntervalMs(interval);
            long candleOpen = (timestamp.toEpochMilli() / intervalMs) * intervalMs;

            klines.computeIfAbsent(symbol, k -> new ConcurrentHashMap<>())
                    .computeIfAbsent(interval, k -> new ArrayList<>());

            List<KlineData> candles = klines.get(symbol).get(interval);
            KlineData last = candles.isEmpty() ? null : candles.get(candles.size() - 1);

            if (last == null || last.getOpenTime() < candleOpen) {
                KlineData kline = new KlineData();
                kline.setOpenTime(candleOpen);
                kline.setCloseTime(candleOpen + intervalMs - 1);
                kline.setOpen(price.toPlainString());
                kline.setHigh(price.toPlainString());
                kline.setLow(price.toPlainString());
                kline.setClose(price.toPlainString());
                kline.setVolume(qty.toPlainString());
                candles.add(kline);

                if (candles.size() > 1000) {
                    candles.remove(0);
                }
            } else {
                BigDecimal prevHigh = new BigDecimal(last.getHigh());
                BigDecimal prevLow = new BigDecimal(last.getLow());
                if (price.compareTo(prevHigh) > 0) last.setHigh(price.toPlainString());
                if (price.compareTo(prevLow) < 0) last.setLow(price.toPlainString());
                last.setClose(price.toPlainString());
                BigDecimal prevVol = new BigDecimal(last.getVolume());
                last.setVolume(prevVol.add(qty).toPlainString());
            }
        }
    }

    public List<KlineData> getKlines(String symbol, String interval, int limit) {
        Map<String, List<KlineData>> symbolKlines = klines.get(symbol);
        if (symbolKlines == null) return generateMockKlines(limit);

        List<KlineData> candles = symbolKlines.get(interval);
        if (candles == null) return generateMockKlines(limit);

        int from = Math.max(0, candles.size() - limit);
        return candles.subList(from, candles.size());
    }

    private List<KlineData> generateMockKlines(int limit) {
        List<KlineData> result = new ArrayList<>();
        BigDecimal price = new BigDecimal("43250");
        long now = System.currentTimeMillis();
        long intervalMs = 3600000;

        for (int i = limit; i >= 0; i--) {
            KlineData k = new KlineData();
            k.setOpenTime(now - i * intervalMs);
            k.setCloseTime(now - (i - 1) * intervalMs);
            BigDecimal open = price;
            double randomDelta = Math.random() * 200 - 100;
            BigDecimal close = open.add(BigDecimal.valueOf(randomDelta));
            k.setOpen(open.toPlainString());
            k.setHigh(open.max(close).add(BigDecimal.valueOf(Math.random() * 50)).toPlainString());
            k.setLow(open.min(close).subtract(BigDecimal.valueOf(Math.random() * 50)).toPlainString());
            k.setClose(close.toPlainString());
            k.setVolume(String.valueOf(Math.random() * 100));
            result.add(k);
            price = close;
        }
        return result;
    }

    private long getIntervalMs(String interval) {
        return switch (interval) {
            case "1m" -> 60_000L;
            case "5m" -> 300_000L;
            case "15m" -> 900_000L;
            case "30m" -> 1_800_000L;
            case "1h" -> 3_600_000L;
            case "4h" -> 14_400_000L;
            case "1d" -> 86_400_000L;
            case "1w" -> 604_800_000L;
            default -> 3_600_000L;
        };
    }
}
