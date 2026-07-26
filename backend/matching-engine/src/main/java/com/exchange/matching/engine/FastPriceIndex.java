package com.exchange.matching.engine;

import com.exchange.matching.model.Order;

import java.util.Arrays;

/**
 * Sorted-array price index — replaces {@link java.util.TreeMap} for order book price levels.
 *
 * <h3>Design Rationale</h3>
 * A hot trading pair (e.g., BTC/USDT) typically has 100–500 active price levels
 * per side. At this scale, a sorted array outperforms a Red-Black Tree:
 * <ul>
 *   <li>Contiguous memory → L1/L2 cache hits dominate</li>
 *   <li>Binary search ~9 comparisons (same asymptotic, far smaller constant)</li>
 *   <li>Best price is always at index 0 — O(1)</li>
 *   <li>Insert/delete shifts are cheap for arrays this small (~1μs)</li>
 * </ul>
 *
 * <h3>Ordering</h3>
 * The sort order is controlled at construction time. Pass {@code true} for
 * ascending (asks — lowest price first), {@code false} for descending
 * (bids — highest price first).
 *
 * <h3>Thread Safety</h3>
 * Not thread-safe. The owning {@link FastOrderBook} is processed by a single
 * Disruptor event handler thread, which guarantees exclusive access.
 */
public class FastPriceIndex {

    private static final int INITIAL_CAPACITY = 256;

    private long[] prices;
    private OrderRingBuffer[] queues;
    private int count;
    private final boolean ascending;

    public FastPriceIndex(boolean ascending) {
        this.ascending = ascending;
        this.prices = new long[INITIAL_CAPACITY];
        this.queues = new OrderRingBuffer[INITIAL_CAPACITY];
        this.count = 0;
    }

    // ── Query ────────────────────────────────────────────

    /**
     * Return the best price (bid=highest, ask=lowest), or -1 if empty.
     */
    public long bestPrice() {
        return count > 0 ? prices[0] : -1;
    }

    /**
     * Return the order queue at the best price, or null if empty.
     */
    public OrderRingBuffer bestQueue() {
        return count > 0 ? queues[0] : null;
    }

    public int size() {
        return count;
    }

    public boolean isEmpty() {
        return count == 0;
    }

    /**
     * Find the index of a price using binary search. Returns -(insertionPoint+1)
     * if not found (same convention as Arrays.binarySearch).
     */
    public int find(long price) {
        int lo = 0, hi = count - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int cmp = compare(prices[mid], price);
            if (cmp < 0) {
                lo = mid + 1;
            } else if (cmp > 0) {
                hi = mid - 1;
            } else {
                return mid; // exact match
            }
        }
        return -(lo + 1); // not found, insertion point
    }

    /**
     * Get price at index.
     */
    public long priceAt(int index) {
        return prices[index];
    }

    /**
     * Get queue at index.
     */
    public OrderRingBuffer queueAt(int index) {
        return queues[index];
    }

    // ── Mutate ───────────────────────────────────────────

    /**
     * Add an order to the price index. If the price level already exists,
     * appends to its queue. Otherwise, creates a new level at the correct
     * sorted position. O(log N) find + amortized O(N) shift.
     *
     * @param order the order to add (must have price set)
     * @return position info for cancellation indexing
     */
    public AddResult add(Order order) {
        long price = order.getPriceLong();
        int idx = find(price);
        int slotIdx;

        if (idx >= 0) {
            // Price level exists: push to existing queue
            queues[idx].push(order);
            slotIdx = queues[idx].lastSlot();
        } else {
            // New price level: insert at insertion point
            idx = -(idx + 1);
            ensureCapacity(count + 1);
            System.arraycopy(prices, idx, prices, idx + 1, count - idx);
            System.arraycopy(queues, idx, queues, idx + 1, count - idx);
            OrderRingBuffer rb = new OrderRingBuffer();
            rb.push(order);
            slotIdx = rb.lastSlot();
            prices[idx] = price;
            queues[idx] = rb;
            count++;
        }
        return new AddResult(idx, slotIdx);
    }

    /** Result of adding an order: where it landed for O(1) lookup. */
    public record AddResult(int priceIndex, int slotIndex) {}

    /**
     * Remove the price level at the given index (e.g., when the best level
     * becomes empty after matching). Shifts subsequent elements left.
     */
    public void removeAt(int index) {
        if (index < 0 || index >= count) return;
        int moveCount = count - index - 1;
        if (moveCount > 0) {
            System.arraycopy(prices, index + 1, prices, index, moveCount);
            System.arraycopy(queues, index + 1, queues, index, moveCount);
        }
        prices[--count] = 0;
        queues[count] = null;
    }

    /**
     * Compact all queues at their current positions. Call periodically
     * (e.g., after processing a batch) to reclaim dead slots.
     */
    public void compactAll() {
        for (int i = 0; i < count; i++) {
            queues[i].compact();
        }
    }

    /**
     * Remove all entries.
     */
    public void clear() {
        Arrays.fill(prices, 0, count, 0L);
        Arrays.fill(queues, 0, count, null);
        count = 0;
    }

    // ── Iteration support ────────────────────────────────

    /**
     * Iterate price levels from best to worst, exposing price + queue.
     * Use for matching: stop when taker is filled or price limit is exceeded.
     */
    public void forEachLevel(LevelConsumer consumer) {
        for (int i = 0; i < count; i++) {
            consumer.accept(i, prices[i], queues[i]);
        }
    }

    @FunctionalInterface
    public interface LevelConsumer {
        /**
         * @param index position in the array (0 = best)
         * @param price fixed-point price at this level
         * @param queue the FIFO order queue at this level
         * @return true to continue iteration, false to stop early
         */
        boolean accept(int index, long price, OrderRingBuffer queue);
    }

    // ── Internal ─────────────────────────────────────────

    private void ensureCapacity(int needed) {
        if (needed <= prices.length) return;
        int newCap = prices.length * 2;
        while (newCap < needed) newCap *= 2;
        prices = Arrays.copyOf(prices, newCap);
        queues = Arrays.copyOf(queues, newCap);
    }

    private int compare(long a, long b) {
        // ascending: natural order; descending: reversed
        int cmp = Long.compare(a, b);
        return ascending ? cmp : -cmp;
    }

    // ── Snapshot ─────────────────────────────────────────

    /**
     * Copy current price levels for external consumption (depth snapshot).
     * Returns a new array; caller may freely mutate it.
     */
    public PriceLevelSnapshot snapshot(int maxLevels) {
        int n = Math.min(count, maxLevels);
        long[] p = new long[n];
        long[] qtys = new long[n];
        for (int i = 0; i < n; i++) {
            p[i] = prices[i];
            qtys[i] = queues[i].liveCount();
        }
        return new PriceLevelSnapshot(p, qtys, n);
    }

    public record PriceLevelSnapshot(long[] prices, long[] quantities, int levels) {}
}
