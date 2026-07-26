package com.exchange.matching.engine;

import com.exchange.matching.model.Order;

import java.util.Arrays;

/**
 * Lock-free, allocation-free ring buffer for FIFO order storage at a price level.
 *
 * <h3>Design Rationale</h3>
 * {@link java.util.LinkedList} causes per-node heap allocation and pointer-chasing
 * cache misses. This ring buffer pre-allocates a fixed-capacity array and uses
 * head/tail cursors for O(1) enqueue/dequeue with zero garbage.
 *
 * <h3>Thread Safety</h3>
 * Single-threaded by contract — the Disruptor event handler serializes all
 * operations on a given OrderBook, so no internal synchronization is needed.
 *
 * <h3>Cancellation</h3>
 * Mid-queue cancellation sets the slot to {@code null}. Poll/peek skip null
 * slots. When dead slots accumulate, {@link #compact()} physically removes them.
 */
public class OrderRingBuffer {

    private static final int DEFAULT_CAPACITY = 1024;

    private final Order[] buffer;
    private final int mask;
    private int head;     // read cursor (oldest order)
    private int tail;     // write cursor (next empty slot)
    private int size;     // logical count (including deleted)
    private int deadCount;

    public OrderRingBuffer() {
        this(DEFAULT_CAPACITY);
    }

    public OrderRingBuffer(int capacity) {
        // Round up to power of 2 for bitwise modulo
        int capped = 1;
        while (capped < capacity) capped <<= 1;
        this.buffer = new Order[capped];
        this.mask = capped - 1;
    }

    /** Append an order to the tail. Amortized O(1). */
    public void push(Order order) {
        buffer[tail] = order;
        tail = (tail + 1) & mask;
        size++;
    }

    /** Return the oldest non-deleted order without removing it, or null if empty. */
    public Order peek() {
        if (isEmpty()) return null;
        int h = head;
        Order o = buffer[h];
        while (o == null && h != tail) {
            h = (h + 1) & mask;
            o = buffer[h];
        }
        return o;
    }

    /** Remove and return the oldest non-deleted order. Skips dead slots. */
    public Order poll() {
        if (isEmpty()) return null;
        while (head != tail) {
            Order o = buffer[head];
            int idx = head;
            head = (head + 1) & mask;
            if (o != null) {
                buffer[idx] = null;
                size--;
                return o;
            }
            deadCount--;
        }
        return null;
    }

    public boolean isEmpty() {
        return size == deadCount;
    }

    public int liveCount() {
        return size - deadCount;
    }

    /** Mark a slot as deleted. Skipped by peek/poll. */
    public void delete(int index) {
        if (buffer[index] != null) {
            buffer[index] = null;
            deadCount++;
        }
    }

    /** Index of the most recently pushed order (for cancellation lookup). */
    public int lastSlot() {
        return tail == 0 ? mask : tail - 1;
    }

    /** Physically remove deleted slots and compact the buffer. */
    public void compact() {
        if (deadCount == 0) return;

        Order[] newBuf = new Order[buffer.length];
        int writeIdx = 0;
        int readIdx = head;
        int remaining = size;
        while (remaining > 0) {
            Order o = buffer[readIdx];
            readIdx = (readIdx + 1) & mask;
            remaining--;
            if (o != null) {
                newBuf[writeIdx++] = o;
            }
        }
        System.arraycopy(newBuf, 0, buffer, 0, buffer.length);
        head = 0;
        tail = writeIdx;
        size = writeIdx;
        deadCount = 0;
    }

    /** Clear all entries. */
    public void clear() {
        Arrays.fill(buffer, null);
        head = 0;
        tail = 0;
        size = 0;
        deadCount = 0;
    }

    @Override
    public String toString() {
        return "OrderRingBuffer{live=" + liveCount() + ", dead=" + deadCount + ", cap=" + buffer.length + "}";
    }
}
