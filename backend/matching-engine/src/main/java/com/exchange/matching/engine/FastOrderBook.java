package com.exchange.matching.engine;

import com.exchange.matching.model.Order;
import lombok.Getter;

import java.util.HashMap;
import java.util.Map;

/**
 * Lock-free, fixed-point order book for a single trading pair.
 *
 * <h3>Architecture</h3>
 * Replaces every hot-path abstraction from {@link OrderBook}:
 * <table>
 *   <tr><th>Old</th><th>New</th><th>Reason</th></tr>
 *   <tr><td>TreeMap</td><td>{@link FastPriceIndex}</td><td>cache-friendly, O(1) best</td></tr>
 *   <tr><td>LinkedList</td><td>{@link OrderRingBuffer}</td><td>zero allocation</td></tr>
 *   <tr><td>BigDecimal</td><td>long (fixed-point)</td><td>~100× faster</td></tr>
 *   <tr><td>ReentrantLock</td><td>Disruptor single-threaded</td><td>no lock overhead</td></tr>
 * </table>
 *
 * <h3>Thread Safety</h3>
 * Not thread-safe — Disruptor handler serializes all access.
 */
public class FastOrderBook {

    @Getter private final long pairId;
    @Getter private final String symbol;
    private final long priceScale;
    private final long qtyScale;

    private final FastPriceIndex bids = new FastPriceIndex(false);
    private final FastPriceIndex asks = new FastPriceIndex(true);

    // O(1) cancellation index
    private final Map<Long, CancelIndex> cancelIndex = new HashMap<>();
    // OrderId → Order (for filled-maker cleanup)
    private final Map<Long, Order> orderById = new HashMap<>();

    @Getter private long lastSequenceId;

    public FastOrderBook(long pairId, String symbol, long priceScale, long qtyScale) {
        this.pairId = pairId;
        this.symbol = symbol;
        this.priceScale = priceScale;
        this.qtyScale = qtyScale;
    }

    // ═══════════════════════════════════════════════
    //  Public
    // ═══════════════════════════════════════════════

    public int process(OrderEvent event) {
        int tc = (event.type == 0) ? matchLimit(event) : matchMarket(event);
        event.tradeCount = tc;
        lastSequenceId++;
        return tc;
    }

    public boolean cancel(long orderId) {
        CancelIndex ci = cancelIndex.remove(orderId);
        if (ci == null) return false;

        FastPriceIndex side = ci.bidSide ? bids : asks;
        OrderRingBuffer queue = side.queueAt(ci.priceIdx);
        if (queue != null) {
            queue.delete(ci.slotIdx);
            if (queue.isEmpty() && side.size() > 0) {
                // Remove empty best level if it was the best
                if (side.priceAt(0) == ci.price) {
                    side.removeAt(0);
                }
            }
        }
        orderById.remove(orderId);
        return true;
    }

    public long bestBidPrice()   { return bids.bestPrice(); }
    public long bestAskPrice()   { return asks.bestPrice(); }
    public int  orderCount()     { return orderById.size(); }

    public FastPriceIndex.PriceLevelSnapshot bidSnapshot(int n) { return bids.snapshot(n); }
    public FastPriceIndex.PriceLevelSnapshot askSnapshot(int n) { return asks.snapshot(n); }

    public void compact() { bids.compactAll(); asks.compactAll(); }
    public void clear()   { bids.clear(); asks.clear(); cancelIndex.clear(); orderById.clear(); }

    // ═══════════════════════════════════════════════
    //  Matching
    // ═══════════════════════════════════════════════

    private int matchLimit(OrderEvent t) {
        return t.isBuy() ? matchLimitBuy(t) : matchLimitSell(t);
    }

    private int matchLimitBuy(OrderEvent t) {
        int c = 0, i = 0, sz = asks.size();
        while (i < sz && t.remainingQty > 0) {
            if (asks.priceAt(i) > t.price) break;
            c += drain(t, asks, i, asks.priceAt(i));
            if (asks.queueAt(i).isEmpty()) { asks.removeAt(i); sz--; } else { i++; }
        }
        if (t.remainingQty > 0 && t.isGtc()) rest(t, true);
        t.status = statusByte(t);
        return c;
    }

    private int matchLimitSell(OrderEvent t) {
        int c = 0, i = 0, sz = bids.size();
        while (i < sz && t.remainingQty > 0) {
            if (bids.priceAt(i) < t.price) break;
            c += drain(t, bids, i, bids.priceAt(i));
            if (bids.queueAt(i).isEmpty()) { bids.removeAt(i); sz--; } else { i++; }
        }
        if (t.remainingQty > 0 && t.isGtc()) rest(t, false);
        t.status = statusByte(t);
        return c;
    }

    private int matchMarket(OrderEvent t) {
        FastPriceIndex side = t.isBuy() ? asks : bids;
        int c = 0, i = 0, sz = side.size();
        while (i < sz && t.remainingQty > 0) {
            c += drain(t, side, i, side.priceAt(i));
            if (side.queueAt(i).isEmpty()) { side.removeAt(i); sz--; } else { i++; }
        }
        t.status = statusByte(t);
        return c;
    }

    // ═══════════════════════════════════════════════
    //  Core drain
    // ═══════════════════════════════════════════════

    private int drain(OrderEvent taker, FastPriceIndex side, int priceIdx, long price) {
        OrderRingBuffer q = side.queueAt(priceIdx);
        int local = 0;
        while (!q.isEmpty() && taker.remainingQty > 0) {
            Order maker = q.peek();
            if (maker == null) { q.poll(); continue; }

            long mRem = maker.getRemainingQtyLong();
            long matchQty = Math.min(taker.remainingQty, mRem);

            // Apply fill
            taker.remainingQty -= matchQty;
            maker.setRemainingQtyLong(mRem - matchQty);
            maker.setExecutedQtyLong(maker.getExecutedQtyLong() + matchQty);
            maker.setExecutedQuoteLong(maker.getExecutedQuoteLong() + price * matchQty / qtyScale);

            if (maker.getRemainingQtyLong() == 0) {
                maker.setStatus(Order.OrderStatus.FILLED);
                long makerId = Long.parseLong(maker.getOrderId());
                cancelIndex.remove(makerId);
                orderById.remove(makerId);
                q.poll();
            } else {
                maker.setStatus(Order.OrderStatus.PARTIALLY_FILLED);
            }
            local++;
        }
        return local;
    }

    // ═══════════════════════════════════════════════
    //  Rest
    // ═══════════════════════════════════════════════

    private void rest(OrderEvent e, boolean bidSide) {
        Order o = restingOrder(e, bidSide);
        FastPriceIndex.AddResult r = (bidSide ? bids : asks).add(o);
        cancelIndex.put(e.orderId, new CancelIndex(bidSide, r.priceIndex(), r.slotIndex(), e.price));
        orderById.put(e.orderId, o);
    }

    private Order restingOrder(OrderEvent e, boolean bidSide) {
        long exec = e.qty - e.remainingQty;
        Order o = new Order();
        o.setOrderId(String.valueOf(e.orderId));
        o.setUserId(e.userId);
        o.setPairId(e.pairId);
        o.setSymbol(symbol);
        o.setSide(bidSide ? Order.OrderSide.BUY : Order.OrderSide.SELL);
        o.setType(Order.OrderType.LIMIT);
        o.setPrice(java.math.BigDecimal.valueOf(e.price, (int) Math.log10(priceScale)));
        o.setOriginalQty(java.math.BigDecimal.valueOf(e.qty, (int) Math.log10(qtyScale)));
        o.setRemainingQty(java.math.BigDecimal.valueOf(e.remainingQty, (int) Math.log10(qtyScale)));
        o.setExecutedQty(java.math.BigDecimal.valueOf(exec, (int) Math.log10(qtyScale)));
        o.setExecutedQuote(java.math.BigDecimal.ZERO);
        o.setStatus(exec > 0 ? Order.OrderStatus.PARTIALLY_FILLED : Order.OrderStatus.NEW);
        o.setTimeInForce(Order.TimeInForce.GTC);
        o.setCreatedAt(java.time.Instant.now());
        o.setPriceLong(e.price);
        o.setOriginalQtyLong(e.qty);
        o.setRemainingQtyLong(e.remainingQty);
        o.setExecutedQtyLong(exec);
        return o;
    }

    // ═══════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════

    private static byte statusByte(OrderEvent e) {
        if (e.remainingQty == 0) return (byte) 2; // FILLED
        if (e.remainingQty < e.qty) return (byte) 1; // PARTIALLY_FILLED
        return (byte) 0; // NEW
    }

    private record CancelIndex(boolean bidSide, int priceIdx, int slotIdx, long price) {}
}
