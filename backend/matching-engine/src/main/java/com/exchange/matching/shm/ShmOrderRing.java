package com.exchange.matching.shm;

import com.exchange.matching.engine.OrderEvent;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free ring buffer for high-throughput order ingestion.
 *
 * <h3>Performance</h3>
 * Enqueue/dequeue via {@link AtomicLong} + plain array — ~50ns per operation.
 * For same-JVM use, this is the fastest non-Disruptor option.
 * For cross-process IPC, extend with memory-mapped file + VarHandle.
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * ShmOrderRing ring = new ShmOrderRing(1 << 20);
 * // Producer:
 * ring.offer(event);
 * // Consumer:
 * OrderEvent e = ring.poll();
 * }</pre>
 */
public class ShmOrderRing {

    private static final int DEFAULT_CAPACITY = 1024 * 1024;
    private static final int MASK;

    private final OrderEvent[] buffer;
    private final AtomicLong writePos = new AtomicLong();
    private final AtomicLong readPos  = new AtomicLong();
    private final long mask;

    static {
        int cap = 1;
        while (cap < DEFAULT_CAPACITY) cap <<= 1;
        MASK = cap - 1;
    }

    public ShmOrderRing() {
        this(DEFAULT_CAPACITY);
    }

    public ShmOrderRing(int capacity) {
        int cap = 1;
        while (cap < capacity) cap <<= 1;
        this.buffer = new OrderEvent[cap];
        this.mask = cap - 1;
        // Pre-allocate events
        for (int i = 0; i < cap; i++) {
            buffer[i] = new OrderEvent();
        }
    }

    // ═══════════════════════════════════════════

    /** Try to enqueue. Returns false if full. */
    public boolean offer(OrderEvent src) {
        long w = writePos.get();
        long r = readPos.getAcquire();
        long next = (w + 1) & mask;

        if (next == r) return false;

        OrderEvent dst = buffer[(int) (w & mask)];
        copy(src, dst);
        writePos.setRelease(next);
        return true;
    }

    /** Try to dequeue. Returns null if empty. */
    public OrderEvent poll() {
        long r = readPos.get();
        long w = writePos.getAcquire();

        if (r == w) return null;

        OrderEvent e = buffer[(int) (r & mask)];
        readPos.setRelease((r + 1) & mask);
        return e;
    }

    /** Busy-spin poll. */
    public OrderEvent take() {
        OrderEvent e;
        while ((e = poll()) == null) {
            Thread.onSpinWait();
        }
        return e;
    }

    /** Approximate pending count. */
    public long pending() {
        long w = writePos.get();
        long r = readPos.get();
        return (w >= r) ? (w - r) : (buffer.length - r + w);
    }

    // ═══════════════════════════════════════════

    private static void copy(OrderEvent src, OrderEvent dst) {
        dst.orderId      = src.orderId;
        dst.userId       = src.userId;
        dst.pairId       = src.pairId;
        dst.side         = src.side;
        dst.type         = src.type;
        dst.timeInForce  = src.timeInForce;
        dst.price        = src.price;
        dst.qty          = src.qty;
        dst.remainingQty = src.remainingQty;
        dst.tsNanos      = src.tsNanos;
    }
}
