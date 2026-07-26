package com.exchange.matching.engine;

import com.exchange.matching.model.Order;
import com.exchange.matching.model.Trade;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central matching engine with tiered matching: Disruptor-based pipelines for
 * hot pairs and locked {@link OrderBook} instances for cold pairs.
 *
 * <h3>Architecture</h3>
 * <pre>
 * MatchingEngine
 *   ├── hotPairs:  ConcurrentHashMap&lt;Long, MatchingPipeline&gt;   (Disruptor + FastOrderBook)
 *   ├── coldPairs:  ConcurrentHashMap&lt;Long, OrderBook&gt;         (TreeMap + ReentrantLock)
 *   └── symbolToPairId: ConcurrentHashMap&lt;String, Long&gt;
 * </pre>
 *
 * <h3>Sharding</h3>
 * In multi-instance deployment, each instance handles a subset of pairs
 * via consistent hashing: {@code shardId = hash(symbol) % shardCount}.
 *
 * <h3>Thread Safety</h3>
 * All public methods are thread-safe. Lookups use ConcurrentHashMap.
 * Processing is delegated to per-pair implementations with their own
 * concurrency strategies.
 */
@Slf4j
@Component
public class MatchingEngine {

    // ── Storage ──────────────────────────────────────

    // Hot pairs: Disruptor-backed pipeline (high throughput, lock-free)
    private final ConcurrentHashMap<Long, MatchingPipeline> hotPairs = new ConcurrentHashMap<>();

    // Cold pairs: traditional locked order book
    private final ConcurrentHashMap<Long, OrderBook> coldPairs = new ConcurrentHashMap<>();

    // Symbol → pairId index
    private final ConcurrentHashMap<String, Long> symbolToPairId = new ConcurrentHashMap<>();

    // Trade listeners
    private final List<TradeListener> tradeListeners = new ArrayList<>();

    // Hot pair symbols (configured at startup)
    private Set<String> hotPairSymbols = Set.of();

    // Default scaling factors
    private long defaultPriceScale = 100;      // 0.01
    private long defaultQtyScale = 1_000_000;  // 0.000001

    // ═══════════════════════════════════════════════
    //  Configuration
    // ═══════════════════════════════════════════════

    /**
     * Configure which symbols get the high-performance pipeline.
     * Call before {@link #initOrderBook}.
     */
    public void setHotPairs(Set<String> symbols) {
        this.hotPairSymbols = symbols != null ? Set.copyOf(symbols) : Set.of();
    }

    public void setDefaultScales(long priceScale, long qtyScale) {
        this.defaultPriceScale = priceScale;
        this.defaultQtyScale = qtyScale;
    }

    // ═══════════════════════════════════════════════
    //  Order Book Lifecycle
    // ═══════════════════════════════════════════════

    /**
     * Initialize an order book for a trading pair.
     * Hot pairs get a Disruptor-backed pipeline; cold pairs get the
     * traditional locked order book.
     */
    public void initOrderBook(long pairId, String symbol, int pricePrecision, int qtyPrecision) {
        symbolToPairId.put(symbol, pairId);

        if (hotPairSymbols.contains(symbol)) {
            hotPairs.computeIfAbsent(pairId, id -> {
                long pScale = (long) Math.pow(10, pricePrecision);
                long qScale = (long) Math.pow(10, qtyPrecision);
                MatchingPipeline pipe = new MatchingPipeline(symbol, pairId, pScale, qScale);

                // Wire trade listener through to existing listeners
                pipe.addTradeListener((orderId, makerId, price, qty) -> {
                    for (TradeListener l : tradeListeners) {
                        try {
                            Trade trade = buildTrade(pipe, orderId, makerId, price, qty);
                            l.onTrade(trade);
                        } catch (Exception e) {
                            log.error("Trade listener error", e);
                        }
                    }
                });

                pipe.start();
                log.info("Hot pair pipeline started: {}", symbol);
                return pipe;
            });
        } else {
            coldPairs.computeIfAbsent(pairId, id ->
                new OrderBook(pairId, symbol, pricePrecision, qtyPrecision));
        }

        log.info("Order book initialized: {} (id={}) hot={}", symbol, pairId,
                  hotPairSymbols.contains(symbol));
    }

    // ═══════════════════════════════════════════════
    //  Order Processing
    // ═══════════════════════════════════════════════

    /**
     * Process an order. Routes to hot pipeline or cold book depending on
     * the trading pair configuration.
     */
    public List<Trade> placeOrder(Order order) {
        OrderBook book = getOrderBook(order.getPairId(), order.getSymbol());
        if (book == null) {
            order.setStatus(Order.OrderStatus.REJECTED);
            log.warn("Order rejected: no book for {}", order.getSymbol());
            return Collections.emptyList();
        }

        MatchingPipeline hotPipe = hotPairs.get(order.getPairId());

        if (hotPipe != null) {
            // Hot path: Disruptor-based matching
            return placeOrderHot(hotPipe, order);
        } else {
            // Cold path: traditional locked matching
            List<Trade> trades = book.processOrder(order);
            for (Trade trade : trades) {
                notifyTradeListeners(trade);
            }
            return trades;
        }
    }

    private List<Trade> placeOrderHot(MatchingPipeline pipe, Order order) {
        long pScale = pipe.getOrderBook().bestBidPrice() > 0 ?
            defaultPriceScale : defaultPriceScale;
        long qScale = defaultQtyScale;

        order.initFixedPoint(pScale, qScale);

        OrderEvent event = new OrderEvent();
        event.fromOrder(order);

        pipe.submitBlocking(event);

        // Update the original order's status and quantities
        order.setStatus(Order.OrderStatus.values()[event.status]);
        order.setRemainingQtyLong(event.remainingQty);
        order.setExecutedQtyLong(event.qty - event.remainingQty);

        // Convert trade results
        List<Trade> trades = new ArrayList<>();
        for (int i = 0; i < event.tradeCount; i++) {
            Trade trade = buildTrade(pipe, event.orderId, event.tradeMakerIds[i],
                                     event.tradePrices[i], event.tradeQtys[i]);
            trades.add(trade);
            notifyTradeListeners(trade);
        }

        if (!trades.isEmpty()) {
            log.info("Hot match: order={}, trades={}", order.getOrderId(), trades.size());
        }
        return trades;
    }

    /**
     * Cancel an order. Routes to the correct pipeline/book.
     */
    public Optional<Order> cancelOrder(String symbol, String orderId) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return Optional.empty();

        MatchingPipeline hotPipe = hotPairs.get(pairId);
        if (hotPipe != null) {
            long oid = Long.parseLong(orderId);
            boolean ok = hotPipe.getOrderBook().cancel(oid);
            if (ok) {
                log.debug("Hot cancel: {}", orderId);
                Order cancelled = new Order();
                cancelled.setOrderId(orderId);
                cancelled.setStatus(Order.OrderStatus.CANCELED);
                return Optional.of(cancelled);
            }
            return Optional.empty();
        }

        OrderBook book = coldPairs.get(pairId);
        if (book == null) return Optional.empty();
        return Optional.ofNullable(book.cancelOrder(orderId));
    }

    // ═══════════════════════════════════════════════
    //  Query
    // ═══════════════════════════════════════════════

    public BigDecimal getBestBid(String symbol) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return null;

        MatchingPipeline hotPipe = hotPairs.get(pairId);
        if (hotPipe != null) {
            long price = hotPipe.getOrderBook().bestBidPrice();
            return price <= 0 ? null :
                BigDecimal.valueOf(price, (int) Math.log10(defaultPriceScale));
        }

        OrderBook book = coldPairs.get(pairId);
        return book != null ? book.getBestBid() : null;
    }

    public BigDecimal getBestAsk(String symbol) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return null;

        MatchingPipeline hotPipe = hotPairs.get(pairId);
        if (hotPipe != null) {
            long price = hotPipe.getOrderBook().bestAskPrice();
            return price <= 0 ? null :
                BigDecimal.valueOf(price, (int) Math.log10(defaultPriceScale));
        }

        OrderBook book = coldPairs.get(pairId);
        return book != null ? book.getBestAsk() : null;
    }

    public OrderBook.DepthSnapshot getDepth(String symbol, int levels) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return null;

        MatchingPipeline hotPipe = hotPairs.get(pairId);
        if (hotPipe != null) {
            FastOrderBook fob = hotPipe.getOrderBook();
            var bSnapshot = fob.bidSnapshot(levels);
            var aSnapshot = fob.askSnapshot(levels);

            // Convert fixed-point to BigDecimal
            int priceDec = (int) Math.log10(defaultPriceScale);
            int qtyDec  = (int) Math.log10(defaultQtyScale);
            List<OrderBook.DepthLevel> bidLevels = new ArrayList<>();
            List<OrderBook.DepthLevel> askLevels = new ArrayList<>();

            for (int i = 0; i < bSnapshot.levels(); i++) {
                bidLevels.add(new OrderBook.DepthLevel(
                    BigDecimal.valueOf(bSnapshot.prices()[i], priceDec),
                    BigDecimal.valueOf(bSnapshot.quantities()[i], qtyDec)));
            }
            for (int i = 0; i < aSnapshot.levels(); i++) {
                askLevels.add(new OrderBook.DepthLevel(
                    BigDecimal.valueOf(aSnapshot.prices()[i], priceDec),
                    BigDecimal.valueOf(aSnapshot.quantities()[i], qtyDec)));
            }
            return new OrderBook.DepthSnapshot(symbol, fob.getLastSequenceId(),
                                                bidLevels, askLevels);
        }

        OrderBook book = coldPairs.get(pairId);
        return book != null ? book.getDepthSnapshot(levels) : null;
    }

    public OrderBook getOrderBook(String symbol) {
        Long pairId = symbolToPairId.get(symbol);
        if (pairId == null) return null;
        MatchingPipeline hot = hotPairs.get(pairId);
        if (hot != null) return null; // hot pair — no direct OrderBook access
        return coldPairs.get(pairId);
    }

    // ═══════════════════════════════════════════════
    //  Shutdown
    // ═══════════════════════════════════════════════

    public void shutdown() {
        hotPairs.values().forEach(MatchingPipeline::shutdown);
        log.info("MatchingEngine shut down: {} hot, {} cold pairs",
                  hotPairs.size(), coldPairs.size());
    }

    // ═══════════════════════════════════════════════
    //  Trade Listener
    // ═══════════════════════════════════════════════

    public void addTradeListener(TradeListener listener) {
        tradeListeners.add(listener);
    }

    private void notifyTradeListeners(Trade trade) {
        for (TradeListener listener : tradeListeners) {
            try {
                listener.onTrade(trade);
            } catch (Exception e) {
                log.error("Trade listener error", e);
            }
        }
    }

    @FunctionalInterface
    public interface TradeListener {
        void onTrade(Trade trade);
    }

    // ═══════════════════════════════════════════════
    //  Internal
    // ═══════════════════════════════════════════════

    private OrderBook getOrderBook(Long pairId, String symbol) {
        if (hotPairs.containsKey(pairId)) return null; // hot path
        OrderBook book = coldPairs.get(pairId);
        if (book == null && symbol != null) {
            book = coldPairs.get(symbolToPairId.get(symbol));
        }
        return book;
    }

    private Trade buildTrade(MatchingPipeline pipe, long takerId, long makerId,
                             long price, long qty) {
        FastOrderBook fob = pipe.getOrderBook();
        return Trade.builder()
            .tradeId("t_" + System.currentTimeMillis() + "_" + takerId)
            .pairId(fob.getPairId())
            .symbol(fob.getSymbol())
            .takerOrderId(String.valueOf(takerId))
            .makerOrderId(String.valueOf(makerId))
            .price(BigDecimal.valueOf(price, (int) Math.log10(defaultPriceScale)))
            .qty(BigDecimal.valueOf(qty, (int) Math.log10(defaultQtyScale)))
            .quoteAmount(BigDecimal.valueOf(price * qty / defaultQtyScale))
            .executedAt(java.time.Instant.now())
            .build();
    }
}
