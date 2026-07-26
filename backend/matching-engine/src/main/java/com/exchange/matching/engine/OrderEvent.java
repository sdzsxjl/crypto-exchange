package com.exchange.matching.engine;

import com.exchange.matching.model.Order;

import java.util.concurrent.CountDownLatch;

/**
 * Disruptor ring-buffer event replacing the per-call {@link Order} allocation.
 *
 * <h3>Object Lifecycle</h3>
 * Instances are pre-allocated by the Disruptor RingBuffer (2^20 slots) and
 * reused continuously — the EventFactory calls the no-arg constructor once per
 * slot, and subsequent match cycles call {@link #reset()} to clear fields
 * without re-allocation.
 *
 * <h3>Fixed-Point Convention</h3>
 * All fields are in pair-native tick/lot precision (e.g., price × 100, qty ×
 * 1_000_000 for BTC/USDT). The {@link FastOrderBook} works exclusively with
 * these longs — no BigDecimal in the hot path.
 */
public class OrderEvent {

    // ── Input (set by producer) ────────────────────────
    public long orderId;
    public long userId;
    public long pairId;
    public byte side;       // 0=BUY, 1=SELL
    public byte type;       // 0=LIMIT, 1=MARKET
    public byte timeInForce; // 0=GTC, 1=IOC, 2=FOK
    public long price;       // 0 for market orders
    public long qty;         // original quantity
    public long remainingQty; // mutable during matching
    public long tsNanos;     // ingestion timestamp

    // ── Output (set by FastOrderBook) ──────────────────
    public byte status;
    public int  tradeCount;
    public long[] tradePrices  = new long[16];
    public long[] tradeQtys    = new long[16];
    public long[] tradeMakerIds = new long[16];

    // Transient: used by submitBlocking to signal completion
    transient CountDownLatch latch;

    /**
     * Reset all fields for reuse. Called by Disruptor's EventTranslator or
     * the pipeline entry point before each publish.
     */
    public void reset() {
        orderId = 0;
        userId = 0;
        pairId = 0;
        side = 0;
        type = 0;
        timeInForce = 0;
        price = 0;
        qty = 0;
        remainingQty = 0;
        status = 0;
        tradeCount = 0;
        // Trade arrays do not need clearing — only tradeCount entries are valid
    }

    /**
     * Populate event from a {@link Order} whose fixed-point fields are
     * already initialized via {@link Order#initFixedPoint(long, long)}.
     */
    public void fromOrder(Order o) {
        this.orderId = Long.parseLong(o.getOrderId());
        this.userId  = o.getUserId();
        this.pairId  = o.getPairId();
        this.side    = (byte) (o.isBuy() ? 0 : 1);
        this.type    = (byte) (o.isLimit() ? 0 : 1);
        this.timeInForce = (byte) o.getTimeInForce().ordinal();
        this.price   = o.getPriceLong();
        this.qty     = o.getOriginalQtyLong();
        this.remainingQty = o.getOriginalQtyLong();
    }

    /**
     * Populate event from raw long values (used by shared memory path).
     */
    public void fromRaw(long orderId, long userId, long pairId, int side, int type,
                        int tif, long price, long qty) {
        this.orderId = orderId;
        this.userId  = userId;
        this.pairId  = pairId;
        this.side    = (byte) side;
        this.type    = (byte) type;
        this.timeInForce = (byte) tif;
        this.price   = price;
        this.qty     = qty;
        this.remainingQty = qty;
    }

    // ── Convenience ────────────────────────────────────

    public boolean isBuy()       { return side == 0; }
    public boolean isSell()      { return side == 1; }
    public boolean isLimit()     { return type == 0; }
    public boolean isMarket()    { return type == 1; }
    public boolean isGtc()       { return timeInForce == 0; }
    public boolean isIoc()       { return timeInForce == 1; }
    public boolean isFok()       { return timeInForce == 2; }
    public boolean isFilled()    { return remainingQty == 0; }

    public void fill(long matchQty, long matchPrice) {
        remainingQty -= matchQty;
    }
}
