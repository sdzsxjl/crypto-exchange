package com.exchange.spot.client;

import com.exchange.common.enums.OrderSide;
import com.exchange.common.enums.OrderStatus;
import com.exchange.common.enums.OrderType;
import com.exchange.common.enums.TimeInForce;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.*;

/**
 * HTTP client for communicating with the matching engine.
 * In production, this would use gRPC for lower latency.
 */
@Slf4j
@Component
public class MatchingEngineClient {

    private final RestTemplate restTemplate;
    private final String matchingEngineUrl;

    public MatchingEngineClient(@Value("${matching.engine.url:http://localhost:8083}") String matchingEngineUrl) {
        this.restTemplate = new RestTemplate();
        this.matchingEngineUrl = matchingEngineUrl;
    }

    /**
     * Initialize a trading pair's order book in the matching engine.
     */
    public void initPair(long pairId, String symbol, int pricePrecision, int qtyPrecision) {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("pairId", pairId);
            body.put("symbol", symbol);
            body.put("pricePrecision", pricePrecision);
            body.put("qtyPrecision", qtyPrecision);

            restTemplate.postForObject(matchingEngineUrl + "/internal/matching/init-pair", body, String.class);
            log.info("Initialized order book: {}", symbol);
        } catch (Exception e) {
            log.warn("Failed to init order book for {}: {}", symbol, e.getMessage());
        }
    }

    /**
     * Place an order and get executed trades.
     */
    @SuppressWarnings("unchecked")
    public MatchResult placeOrder(OrderRequest request) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("orderId", request.orderId());
            body.put("userId", request.userId());
            body.put("pairId", request.pairId());
            body.put("symbol", request.symbol());
            body.put("side", request.side().name());
            body.put("type", request.type().name());
            body.put("price", request.price());
            body.put("stopPrice", request.stopPrice());
            body.put("quantity", request.quantity());
            body.put("timeInForce", request.timeInForce().name());

            Map<String, Object> response = restTemplate.postForObject(
                    matchingEngineUrl + "/internal/matching/order", body, Map.class);

            if (response == null) {
                return new MatchResult(request.orderId(), "REJECTED", BigDecimal.ZERO,
                        BigDecimal.ZERO, request.quantity(), List.of());
            }

            String status = (String) response.get("status");
            BigDecimal executedQty = toBigDecimal(response.get("executedQty"));
            BigDecimal executedQuote = toBigDecimal(response.get("executedQuote"));
            BigDecimal remainingQty = toBigDecimal(response.get("remainingQty"));

            // Parse trades
            List<TradeInfo> trades = new ArrayList<>();
            Object tradesObj = response.get("trades");
            if (tradesObj instanceof List) {
                for (Object t : (List<Object>) tradesObj) {
                    Map<String, Object> tradeMap = (Map<String, Object>) t;
                    trades.add(new TradeInfo(
                            (String) tradeMap.get("tradeId"),
                            (String) tradeMap.get("makerOrderId"),
                            (String) tradeMap.get("takerOrderId"),
                            toLong(tradeMap.get("makerUserId")),
                            toLong(tradeMap.get("takerUserId")),
                            toBigDecimal(tradeMap.get("price")),
                            toBigDecimal(tradeMap.get("qty")),
                            toBigDecimal(tradeMap.get("quoteAmount")),
                            Boolean.TRUE.equals(tradeMap.get("buyerMaker"))
                    ));
                }
            }

            return new MatchResult(request.orderId(), status, executedQty, executedQuote, remainingQty, trades);
        } catch (Exception e) {
            log.error("Error placing order to matching engine: {}", e.getMessage(), e);
            return new MatchResult(request.orderId(), "REJECTED", BigDecimal.ZERO,
                    BigDecimal.ZERO, request.quantity(), List.of());
        }
    }

    /**
     * Cancel an order in the matching engine.
     */
    public boolean cancelOrder(String symbol, String orderId) {
        try {
            String url = matchingEngineUrl + "/internal/matching/order?symbol=" + symbol + "&orderId=" + orderId;
            restTemplate.delete(url);
            return true;
        } catch (Exception e) {
            log.error("Error canceling order: {}", e.getMessage());
            return false;
        }
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
        try {
            return new BigDecimal(value.toString());
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private Long toLong(Object value) {
        if (value == null) return 0L;
        if (value instanceof Number) return ((Number) value).longValue();
        try {
            return Long.parseLong(value.toString());
        } catch (Exception e) {
            return 0L;
        }
    }

    // --- Inner types ---

    public record OrderRequest(
            String orderId, Long userId, long pairId, String symbol,
            OrderSide side, OrderType type,
            BigDecimal price, BigDecimal stopPrice, BigDecimal quantity,
            TimeInForce timeInForce) {}

    public record MatchResult(
            String orderId, String status,
            BigDecimal executedQty, BigDecimal executedQuote,
            BigDecimal remainingQty, List<TradeInfo> trades) {}

    public record TradeInfo(
            String tradeId, String makerOrderId, String takerOrderId,
            Long makerUserId, Long takerUserId,
            BigDecimal price, BigDecimal qty, BigDecimal quoteAmount,
            boolean buyerMaker) {}
}
