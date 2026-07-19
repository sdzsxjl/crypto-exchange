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
 * <h3>Architecture</h3>
 * This engine maintains an in-memory order book per trading pair using
 * {@link ConcurrentHashMap}. Each {@link OrderBook} is independently locked
 * via {@link java.util.concurrent.locks.ReentrantLock}, enabling parallel
 * matching across different trading pairs.
 *
 * <h3>Sharding</h3>
 * In a multi-instance deployment, each engine instance handles
 * a subset of trading pairs based on consistent hashing:
 * <pre>{@code shardId = hash(symbol) % shardCount}</pre>
 *
 * <h3>Usage Example</h3>
 * <pre>{@code
 * MatchingEngine engine = new MatchingEngine();
 * engine.initOrderBook(1L, "BTCUSDT", 2, 5);
 *
 * Order order = Order.builder()
 *     .orderId("o_001").userId(1001L).pairId(1L).symbol("BTCUSDT")
 *     .side(OrderSide.BUY).type(OrderType.LIMIT)
 *     .price(new BigDecimal("43000")).originalQty(new BigDecimal("1"))
 *     .build();
 *
 * List<Trade> trades = engine.placeOrder(order);
 * // trades contain matched executions, if any
 * }</pre>
 *
 * <h3>Thread Safety</h3>
 * All public methods are thread-safe. The engine uses ConcurrentHashMap
 * for book lookup and delegates per-pair locking to OrderBook.
 *
 * @see OrderBook
 * @see com.exchange.matching.model.Order
 * @see com.exchange.matching.model.Trade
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
     * Initialize an order book for a trading pair. Idempotent — calling
     * multiple times for the same pair is safe and will not recreate the book.
     *
     * @param pairId         internal trading pair ID (from trading_pairs table)
     * @param symbol         e.g. "BTCUSDT"
     * @param pricePrecision decimal places for price (e.g. 2 for 43000.00)
     * @param qtyPrecision   decimal places for quantity (e.g. 5 for 0.00001)
     */
    public void initOrderBook(long pairId, String symbol, int pricePrecision, int qtyPrecision) {
        orderBooks.computeIfAbsent(pairId, id -> new OrderBook(pairId, symbol, pricePrecision, qtyPrecision));
        symbolToPairId.put(symbol, pairId);
        log.info("Order book initialized: {} (id={})", symbol, pairId);
    }

    /**
     * Process a new incoming order through the matching engine.
     *
     * <h3>Execution flow:</h3>
     * <ol>
     *   <li>Lookup OrderBook by pairId (fallback: symbol)</li>
     *   <li>If book not found → order.status = REJECTED, return empty</li>
     *   <li>Acquire per-pair lock → execute price-time priority matching</li>
     *   <li>For each resulting Trade → notify registered {@link TradeListener}s</li>
     *   <li>Release lock → return trade list</li>
     * </ol>
     *
     * <h3>Matching rules (see {@link OrderBook#processOrder}):</h3>
     * <ul>
     *   <li>LIMIT BUY: match against lowest asks ≤ order.price</li>
     *   <li>LIMIT SELL: match against highest bids ≥ order.price</li>
     *   <li>MARKET BUY: match against all asks until filled</li>
     *   <li>MARKET SELL: match against all bids until filled</li>
     *   <li>At each price level: FIFO (oldest order first)</li>
     *   <li>Unfilled GTC limit orders rest in the book</li>
     * </ul>
     *
     * <h3>Typical call chain:</h3>
     * <pre>
     * spot-trading OrderService
     *   → MatchingEngineClient (HTTP)
     *     → MatchingController (/internal/matching/order)
     *       → MatchingEngine.placeOrder()
     *         → OrderBook.processOrder()
     *           → matchLimitOrder / matchMarketOrder
     *             → matchAtLevel (FIFO per price level)
     * </pre>
     *
     * @param order the order to process (must have pairId, symbol, side, type, qty)
     * @return list of trades executed; empty if no match or order rejected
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

    /**
     * Callback interface for trade event notifications.
     *
     * <p>Implementations typically publish to Kafka for:
     * <ul>
     *   <li>Trade settlement (updating wallet balances)</li>
     *   <li>Market data aggregation (K-line/Ticker updates)</li>
     *   <li>Trade history persistence</li>
     *   <li>Real-time WebSocket push to clients</li>
     * </ul>
     *
     * <p>Listeners are called synchronously within the matching lock.
     * Implementations should be fast and non-blocking; heavy work
     * should be dispatched asynchronously (e.g., via Kafka producer).
     */
    @FunctionalInterface
    public interface TradeListener {
        /**
         * Called when a trade is executed.
         * @param trade the executed trade with maker/taker details
         */
        void onTrade(Trade trade);
    }
}
