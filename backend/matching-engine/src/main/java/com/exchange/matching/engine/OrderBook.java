package com.exchange.matching.engine;

import com.exchange.matching.model.Order;
import com.exchange.matching.model.Trade;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Core order book for a single trading pair.
 *
 * Uses two Red-Black Trees (TreeMap):
 * - Bids: descending price order (highest bid first)
 * - Asks: ascending price order (lowest ask first)
 *
 * At each price level, orders are stored in FIFO order (LinkedList).
 * Supports O(1) order cancellation via a HashMap index.
 *
 * Thread-safe via a per-pair ReentrantLock.
 */
@Slf4j
@Getter
public class OrderBook {

    private final long pairId;
    private final String symbol;

    // Bids: highest price first
    private final TreeMap<BigDecimal, PriceLevel> bids = new TreeMap<>(Collections.reverseOrder());
    // Asks: lowest price first
    private final TreeMap<BigDecimal, PriceLevel> asks = new TreeMap<>();

    // O(1) order lookup for cancellation
    private final Map<String, Order> orderIndex = new HashMap<>();

    private final ReentrantLock lock = new ReentrantLock(true);

    private long lastSequenceId = 0;

    private final int priceScale;
    private final int qtyScale;

    public OrderBook(long pairId, String symbol, int priceScale, int qtyScale) {
        this.pairId = pairId;
        this.symbol = symbol;
        this.priceScale = priceScale;
        this.qtyScale = qtyScale;
    }

    /**
     * Process an incoming order. Returns list of trades executed.
     */
    public List<Trade> processOrder(Order order) {
        lock.lock();
        try {
            List<Trade> trades = new ArrayList<>();

            switch (order.getType()) {
                case LIMIT -> matchLimitOrder(order, trades);
                case MARKET -> matchMarketOrder(order, trades);
                default -> throw new IllegalArgumentException("Unsupported order type: " + order.getType());
            }

            lastSequenceId++;
            return trades;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Cancel an order by ID. Returns the canceled order, or null if not found.
     */
    public Order cancelOrder(String orderId) {
        lock.lock();
        try {
            Order order = orderIndex.remove(orderId);
            if (order == null) return null;

            BigDecimal price = order.getPrice();
            TreeMap<BigDecimal, PriceLevel> side = order.isBuy() ? bids : asks;
            PriceLevel level = side.get(price);
            if (level != null) {
                level.removeOrder(orderId);
                if (level.isEmpty()) {
                    side.remove(price);
                }
            }
            order.setStatus(Order.OrderStatus.CANCELED);
            log.debug("Order canceled: {} at price {}", orderId, price);
            return order;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Get best bid price, or null if no bids.
     */
    public BigDecimal getBestBid() {
        try {
            lock.lock();
            return bids.isEmpty() ? null : bids.firstKey();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Get best ask price, or null if no asks.
     */
    public BigDecimal getBestAsk() {
        try {
            lock.lock();
            return asks.isEmpty() ? null : asks.firstKey();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Get order book depth snapshot.
     */
    public DepthSnapshot getDepthSnapshot(int levels) {
        lock.lock();
        try {
            List<DepthLevel> bidLevels = new ArrayList<>();
            List<DepthLevel> askLevels = new ArrayList<>();

            int count = 0;
            for (Map.Entry<BigDecimal, PriceLevel> entry : bids.entrySet()) {
                if (count++ >= levels) break;
                bidLevels.add(new DepthLevel(entry.getKey(), entry.getValue().getTotalQty()));
            }

            count = 0;
            for (Map.Entry<BigDecimal, PriceLevel> entry : asks.entrySet()) {
                if (count++ >= levels) break;
                askLevels.add(new DepthLevel(entry.getKey(), entry.getValue().getTotalQty()));
            }

            return new DepthSnapshot(symbol, lastSequenceId, bidLevels, askLevels);
        } finally {
            lock.unlock();
        }
    }

    // --- Matching Logic ---

    private void matchLimitOrder(Order taker, List<Trade> trades) {
        if (taker.isBuy()) {
            // Buy: match against lowest asks
            Iterator<Map.Entry<BigDecimal, PriceLevel>> askIter = asks.entrySet().iterator();
            while (askIter.hasNext() && taker.getRemainingQty().compareTo(BigDecimal.ZERO) > 0) {
                Map.Entry<BigDecimal, PriceLevel> entry = askIter.next();
                BigDecimal price = entry.getKey();

                // Check if price is acceptable
                if (price.compareTo(taker.getPrice()) > 0) break;

                PriceLevel level = entry.getValue();
                matchAtLevel(taker, level, price, trades);

                // Remove empty price levels
                if (level.isEmpty()) {
                    askIter.remove();
                }
            }

            // If not fully filled and GTC, add to bid book
            if (taker.getRemainingQty().compareTo(BigDecimal.ZERO) > 0
                    && taker.getTimeInForce() == Order.TimeInForce.GTC) {
                addToBook(taker, bids);
            } else {
                updateTakerStatus(taker);
            }
        } else {
            // Sell: match against highest bids
            Iterator<Map.Entry<BigDecimal, PriceLevel>> bidIter = bids.entrySet().iterator();
            while (bidIter.hasNext() && taker.getRemainingQty().compareTo(BigDecimal.ZERO) > 0) {
                Map.Entry<BigDecimal, PriceLevel> entry = bidIter.next();
                BigDecimal price = entry.getKey();

                // Check if price is acceptable
                if (price.compareTo(taker.getPrice()) < 0) break;

                PriceLevel level = entry.getValue();
                matchAtLevel(taker, level, price, trades);

                if (level.isEmpty()) {
                    bidIter.remove();
                }
            }

            if (taker.getRemainingQty().compareTo(BigDecimal.ZERO) > 0
                    && taker.getTimeInForce() == Order.TimeInForce.GTC) {
                addToBook(taker, asks);
            } else {
                updateTakerStatus(taker);
            }
        }
    }

    private void matchMarketOrder(Order taker, List<Trade> trades) {
        if (taker.isBuy()) {
            Iterator<Map.Entry<BigDecimal, PriceLevel>> askIter = asks.entrySet().iterator();
            while (askIter.hasNext() && taker.getRemainingQty().compareTo(BigDecimal.ZERO) > 0) {
                Map.Entry<BigDecimal, PriceLevel> entry = askIter.next();
                PriceLevel level = entry.getValue();
                matchAtLevel(taker, level, entry.getKey(), trades);
                if (level.isEmpty()) {
                    askIter.remove();
                }
            }
        } else {
            Iterator<Map.Entry<BigDecimal, PriceLevel>> bidIter = bids.entrySet().iterator();
            while (bidIter.hasNext() && taker.getRemainingQty().compareTo(BigDecimal.ZERO) > 0) {
                Map.Entry<BigDecimal, PriceLevel> entry = bidIter.next();
                PriceLevel level = entry.getValue();
                matchAtLevel(taker, level, entry.getKey(), trades);
                if (level.isEmpty()) {
                    bidIter.remove();
                }
            }
        }
        // Update taker status after market order matching
        updateTakerStatus(taker);
    }

    /**
     * Update taker order status based on fill state.
     */
    private void updateTakerStatus(Order taker) {
        if (taker.isFilled()) {
            taker.setStatus(Order.OrderStatus.FILLED);
        } else if (taker.getExecutedQty().compareTo(BigDecimal.ZERO) > 0) {
            taker.setStatus(Order.OrderStatus.PARTIALLY_FILLED);
        }
        // If no fill, status remains NEW (order could not be matched)
    }

    private void matchAtLevel(Order taker, PriceLevel level, BigDecimal matchPrice, List<Trade> trades) {
        Iterator<Order> iter = level.getOrders().iterator();
        while (iter.hasNext() && taker.getRemainingQty().compareTo(BigDecimal.ZERO) > 0) {
            Order maker = iter.next();

            BigDecimal matchQty = taker.getRemainingQty().min(maker.getRemainingQty());

            // Execute trade
            taker.setRemainingQty(taker.getRemainingQty().subtract(matchQty));
            taker.setExecutedQty(taker.getExecutedQty().add(matchQty));
            taker.setExecutedQuote(taker.getExecutedQuote().add(matchPrice.multiply(matchQty)));

            maker.setRemainingQty(maker.getRemainingQty().subtract(matchQty));
            maker.setExecutedQty(maker.getExecutedQty().add(matchQty));
            maker.setExecutedQuote(maker.getExecutedQuote().add(matchPrice.multiply(matchQty)));

            // Update maker status
            if (maker.isFilled()) {
                maker.setStatus(Order.OrderStatus.FILLED);
                orderIndex.remove(maker.getOrderId());
                iter.remove();
            } else {
                maker.setStatus(Order.OrderStatus.PARTIALLY_FILLED);
            }

            // Create trade
            Trade trade = Trade.builder()
                    .tradeId(generateTradeId())
                    .pairId(pairId)
                    .symbol(symbol)
                    .makerOrderId(maker.getOrderId())
                    .takerOrderId(taker.getOrderId())
                    .makerUserId(maker.getUserId())
                    .takerUserId(taker.getUserId())
                    .price(matchPrice)
                    .qty(matchQty)
                    .quoteAmount(matchPrice.multiply(matchQty))
                    .buyerMaker(maker.isBuy())
                    .executedAt(java.time.Instant.now())
                    .build();
            trades.add(trade);
        }
    }

    private void addToBook(Order order, TreeMap<BigDecimal, PriceLevel> side) {
        // Update taker status
        if (order.isFilled()) {
            order.setStatus(Order.OrderStatus.FILLED);
        } else {
            order.setStatus(order.getExecutedQty().compareTo(BigDecimal.ZERO) > 0
                    ? Order.OrderStatus.PARTIALLY_FILLED
                    : Order.OrderStatus.NEW);
        }

        if (!order.isFilled()) {
            PriceLevel level = side.computeIfAbsent(order.getPrice(), k -> new PriceLevel());
            level.addOrder(order);
            orderIndex.put(order.getOrderId(), order);
        }
    }

    private String generateTradeId() {
        return "t_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8);
    }

    // --- Inner classes ---

    /**
     * Price level with FIFO order queue.
     */
    public static class PriceLevel {
        @Getter
        private final LinkedList<Order> orders = new LinkedList<>();
        @Getter
        private BigDecimal totalQty = BigDecimal.ZERO;

        public void addOrder(Order order) {
            orders.addLast(order);
            totalQty = totalQty.add(order.getRemainingQty());
        }

        public void removeOrder(String orderId) {
            orders.removeIf(o -> o.getOrderId().equals(orderId));
            totalQty = orders.stream()
                    .map(Order::getRemainingQty)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public boolean isEmpty() {
            return orders.isEmpty();
        }
    }

    public record DepthLevel(BigDecimal price, BigDecimal amount) {}

    public record DepthSnapshot(String symbol, long lastUpdateId,
                                 List<DepthLevel> bids, List<DepthLevel> asks) {}
}
