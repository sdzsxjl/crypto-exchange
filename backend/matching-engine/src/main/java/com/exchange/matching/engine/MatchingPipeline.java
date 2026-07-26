package com.exchange.matching.engine;

import com.lmax.disruptor.*;
import com.lmax.disruptor.dsl.Disruptor;
import com.lmax.disruptor.dsl.ProducerType;
import com.lmax.disruptor.util.DaemonThreadFactory;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Disruptor-based matching pipeline for a single trading pair (one shard).
 *
 * <h3>Architecture</h3>
 * <pre>
 * Producers (Gateway threads)
 *   │ claim slot → write event → commit
 *   ▼
 * RingBuffer (2^20 slots, pre-allocated)
 *   │
 *   ▼
 * EventHandler (single thread, pinned)
 *   │ → FastOrderBook.process(event)
 *   │ → batch flush (endOfBatch)
 *   ▼
 * Result consumers (async callbacks)
 * </pre>
 *
 * <h3>Performance Tuning</h3>
 * <ul>
 *   <li>{@link BusySpinWaitStrategy}: lowest latency (burns CPU — use on dedicated core)</li>
 *   <li>{@link ProducerType#MULTI}: multiple gateway threads producing</li>
 *   <li>Ring size 2^20: can absorb 1M orders of burst without backpressure</li>
 * </ul>
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * MatchingPipeline pipeline = new MatchingPipeline("BTCUSDT", 1L, 100, 1000000L);
 * pipeline.start();
 * pipeline.submit(orderEvent);   // non-blocking
 * pipeline.submitBlocking(orderEvent); // blocks until processed
 * pipeline.shutdown();
 * }</pre>
 */
@Slf4j
public class MatchingPipeline {

    private static final int RING_SIZE = 1024 * 1024; // 2^20

    @Getter private final String symbol;
    private final long pairId;
    private final long priceScale;
    private final long qtyScale;

    @Getter private FastOrderBook orderBook;
    private Disruptor<OrderEvent> disruptor;
    private RingBuffer<OrderEvent> ringBuffer;
    private volatile boolean running;

    // Callbacks invoked after each event is processed (inside handler thread)
    private final List<TradeListener> listeners = new ArrayList<>();

    public MatchingPipeline(String symbol, long pairId, long priceScale, long qtyScale) {
        this.symbol = symbol;
        this.pairId = pairId;
        this.priceScale = priceScale;
        this.qtyScale = qtyScale;
    }

    // ═══════════════════════════════════════════════
    //  Lifecycle
    // ═══════════════════════════════════════════════

    /** Start the Disruptor and create the order book. */
    public void start() {
        this.orderBook = new FastOrderBook(pairId, symbol, priceScale, qtyScale);

        disruptor = new Disruptor<>(
            OrderEvent::new,
            RING_SIZE,
            DaemonThreadFactory.INSTANCE,
            ProducerType.MULTI,
            new BusySpinWaitStrategy()
        );

        // Single event handler: matching + trade callbacks
        disruptor.handleEventsWith(this::handleEvent);

        disruptor.start();
        ringBuffer = disruptor.getRingBuffer();
        running = true;
        log.info("Matching pipeline started: symbol={}, ringSize={}", symbol, RING_SIZE);
    }

    /** Graceful shutdown. Drains remaining events. */
    public void shutdown() {
        running = false;
        if (disruptor != null) {
            try {
                disruptor.shutdown(5, TimeUnit.SECONDS);
            } catch (com.lmax.disruptor.TimeoutException e) {
                log.warn("Disruptor shutdown timed out for {}", symbol);
                Thread.currentThread().interrupt();
            }
        }
        log.info("Matching pipeline stopped: symbol={}", symbol);
    }

    // ═══════════════════════════════════════════════
    //  Submission (non-blocking)
    // ═══════════════════════════════════════════════

    /**
     * Submit an order event to the pipeline. Non-blocking — returns immediately.
     * The event is processed asynchronously by the Disruptor handler thread.
     *
     * @param event populated with input fields; check event.status after processing
     */
    public void submit(OrderEvent event) {
        long seq = ringBuffer.next();
        try {
            OrderEvent slot = ringBuffer.get(seq);
            copyEvent(event, slot);
        } finally {
            ringBuffer.publish(seq);
        }
    }

    /**
     * Submit and block until processed. For latency-sensitive sync paths.
     */
    public void submitBlocking(OrderEvent event) {
        CountDownLatch latch = new CountDownLatch(1);
        long seq = ringBuffer.next();
        try {
            OrderEvent slot = ringBuffer.get(seq);
            copyEvent(event, slot);
            slot.latch = latch; // attach latch for notification
        } finally {
            ringBuffer.publish(seq);
        }
        try {
            latch.await(100, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ═══════════════════════════════════════════════
    //  Listeners
    // ═══════════════════════════════════════════════

    public void addTradeListener(TradeListener listener) {
        listeners.add(listener);
    }

    /** Called synchronously within the handler thread after each match. */
    @FunctionalInterface
    public interface TradeListener {
        void onTrade(long orderId, long makerOrderId, long price, long qty);
    }

    // ═══════════════════════════════════════════════
    //  Internal
    // ═══════════════════════════════════════════════

    private void handleEvent(OrderEvent event, long sequence, boolean endOfBatch) {
        orderBook.process(event);

        // Notify listeners for each trade
        for (int i = 0; i < event.tradeCount; i++) {
            for (TradeListener l : listeners) {
                try {
                    l.onTrade(event.orderId, event.tradeMakerIds[i],
                              event.tradePrices[i], event.tradeQtys[i]);
                } catch (Exception e) {
                    log.error("Trade listener error", e);
                }
            }
        }

        // Periodic compaction
        if (endOfBatch) {
            orderBook.compact();
        }

        // Signal blocking caller
        if (event.latch != null) {
            event.latch.countDown();
        }
    }

    private static void copyEvent(OrderEvent src, OrderEvent dst) {
        dst.orderId = src.orderId;
        dst.userId = src.userId;
        dst.pairId = src.pairId;
        dst.side = src.side;
        dst.type = src.type;
        dst.timeInForce = src.timeInForce;
        dst.price = src.price;
        dst.qty = src.qty;
        dst.remainingQty = src.remainingQty;
        dst.tsNanos = src.tsNanos;
    }
}
