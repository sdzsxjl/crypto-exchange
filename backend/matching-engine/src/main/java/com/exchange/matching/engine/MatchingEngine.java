package com.exchange.matching.engine;

import com.exchange.matching.model.Order;
import com.exchange.matching.model.Trade;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central matching engine that manages order books for all trading pairs.
 *
 * Sharding: In a multi-instance deployment, each engine instance handles
 * a subset of trading pairs based on consistent hashing.
 */
@Slf4j
@Component
public class MatchingEngine {

    // pairId -> OrderBook
    private final ConcurrentHashMap<Long, OrderBook> orderBooks = new ConcurrentHashMap<>();

    // symbol -> pairId mapping
    private final ConcurrentHashMap<String, Long> symbolToPairId = new ConcurrentHashMap<>();

    // Trade listeners (e.g., for Kafka publishing, market data updates)
    private final List<TradeListener> tradeListeners = new ArrayList<>();

    /**
     * Initialize an order book for a trading pair.
     */
    public void initOrderBook(long pairId, String symbol, int pricePrecision, int qtyPrecision) {
        orderBooks.computeIfAbsent(pairId, id -> new OrderBook(pairId, symbol, pricePrecision, qtyPrecision));
        symbolToPairId.put(symbol, pairId);
        log.info("Order book initialized: {} (id={})", symbol, pairId);
    }

    /**
     * Process a new incoming order. Returns list of trades.
     */
    public List<Trade> placeOrder(Order order) {
        OrderBook book = getOrderBook(order.getPairId(), order.getSymbol());
        if (book == null) {
            order.setStatus(Order.OrderStatus.REJECTED);
            log.warn("Order rejected: no order book for {}", order.getSymbol());
            return Collections.emptyList();
        }

        List<Trade> trades = book.processOrder(order);

        // Notify listeners
        for (Trade trade : trades) {
            notifyTradeListeners(trade);
        }

        if (!trades.isEmpty()) {
            log.info("Order {} matched: {} trades", order.getOrderId(), trades.size());
        }

        return trades;
    }

    /**
     * Cancel an order.
     */
    public Optional<Order> cancelOrder(String symbol, String orderId) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return Optional.empty();

        OrderBook book = orderBooks.get(pairId);
        if (book == null) return Optional.empty();

        return Optional.ofNullable(book.cancelOrder(orderId));
    }

    /**
     * Get best bid price.
     */
    public BigDecimal getBestBid(String symbol) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return null;
        OrderBook book = orderBooks.get(pairId);
        return book != null ? book.getBestBid() : null;
    }

    /**
     * Get best ask price.
     */
    public BigDecimal getBestAsk(String symbol) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return null;
        OrderBook book = orderBooks.get(pairId);
        return book != null ? book.getBestAsk() : null;
    }

    /**
     * Get order book depth snapshot.
     */
    public OrderBook.DepthSnapshot getDepth(String symbol, int levels) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return null;
        OrderBook book = orderBooks.get(pairId);
        return book != null ? book.getDepthSnapshot(levels) : null;
    }

    public OrderBook getOrderBook(String symbol) {
        Long pairId = symbolToPairId.get(symbol);
        return pairId != null ? orderBooks.get(pairId) : null;
    }

    private OrderBook getOrderBook(Long pairId, String symbol) {
        OrderBook book = orderBooks.get(pairId);
        if (book == null && symbol != null) {
            book = orderBooks.get(symbolToPairId.get(symbol));
        }
        return book;
    }

    public void addTradeListener(TradeListener listener) {
        tradeListeners.add(listener);
    }

    private void notifyTradeListeners(Trade trade) {
        for (TradeListener listener : tradeListeners) {
            try {
                listener.onTrade(trade);
            } catch (Exception e) {
                log.error("Error notifying trade listener", e);
            }
        }
    }

    @FunctionalInterface
    public interface TradeListener {
        void onTrade(Trade trade);
    }
}
