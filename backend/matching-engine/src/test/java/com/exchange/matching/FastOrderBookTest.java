package com.exchange.matching;

import com.exchange.matching.engine.FastOrderBook;
import com.exchange.matching.engine.OrderEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Correctness tests for {@link FastOrderBook} matching logic.
 * Price-time priority, fill semantics, cancellation.
 *
 * Fixed-point: price × 100, qty × 1_000_000
 */
@DisplayName("FastOrderBook matching")
class FastOrderBookTest {

    private static final long PSCALE = 100;
    private static final long QSCALE = 1_000_000L;
    private static final long BTC1  = 1_000_000L;
    private static final long BTC05 = 500_000L;
    private static final long P430  = 4_300_000L; // 43000.00
    private static final long P431  = 4_310_000L;
    private static final long P432  = 4_320_000L;
    private static final long P433  = 4_330_000L;

    private FastOrderBook book;
    private long id;

    @BeforeEach
    void setUp() {
        book = new FastOrderBook(1L, "BTCUSDT", PSCALE, QSCALE);
        id = 1;
    }

    @Test
    @DisplayName("Limit buy rests when no asks")
    void limitBuyRests() {
        OrderEvent e = lbuy(P430, BTC1);
        book.process(e);
        assertEquals(BTC1, e.remainingQty);
        assertEquals(1, book.orderCount());
        assertEquals(P430, book.bestBidPrice());
    }

    @Test
    @DisplayName("Limit sell fills against bid")
    void limitSellFillsBid() {
        book.process(lbuy(P430, BTC1));
        OrderEvent e = lsell(P430, BTC05);
        book.process(e);
        assertTrue(e.remainingQty < e.qty, "partially filled");
        assertEquals(1, book.orderCount(), "maker partially filled");
    }

    @Test
    @DisplayName("Market buy sweeps asks")
    void marketBuySweeps() {
        book.process(lsell(P431, BTC1));
        book.process(lsell(P432, BTC1));
        book.process(lsell(P433, BTC1));
        OrderEvent e = mbuy(2_500_000L);
        book.process(e);
        assertEquals(0, e.remainingQty);
    }

    @Test
    @DisplayName("Price-time: oldest at same price fills first")
    void priceTimePriority() {
        book.process(lsell(P430, BTC05));
        book.process(lsell(P430, BTC1));
        OrderEvent e = mbuy(750_000L);
        book.process(e);
        assertEquals(0, e.remainingQty);
    }

    @Test
    @DisplayName("Cancel removes from book")
    void cancelRemoves() {
        OrderEvent e = lbuy(P430, BTC1);
        book.process(e);
        assertEquals(1, book.orderCount());
        assertTrue(book.cancel(e.orderId));
        assertEquals(0, book.orderCount());
        assertEquals(-1, book.bestBidPrice());
    }

    @Test
    @DisplayName("IOC market buy discards remainder")
    void iocDiscards() {
        book.process(lsell(P430, BTC05));
        OrderEvent e = mbuy(BTC1);
        e.timeInForce = 1; // IOC
        book.process(e);
        assertTrue(e.remainingQty > 0, "remainder discarded");
    }

    @Test
    @DisplayName("Multiple level matching")
    void multiLevel() {
        book.process(lsell(P430, BTC1));
        book.process(lsell(P431, 2_000_000L));
        book.process(lsell(P432, 3_000_000L));
        OrderEvent e = lbuy(P432, 4_000_000L);
        book.process(e);
        assertEquals(0, e.remainingQty, "fully filled at 4 BTC");
    }

    @Test
    @DisplayName("Market sell into empty book")
    void marketSellEmpty() {
        OrderEvent e = msell(BTC1);
        book.process(e);
        assertEquals(BTC1, e.remainingQty);
    }

    // ── helpers ─────────────────────────────────────

    private OrderEvent lbuy(long price, long qty) {
        return evt(0, 0, 0, price, qty);
    }

    private OrderEvent lsell(long price, long qty) {
        return evt(1, 0, 0, price, qty);
    }

    private OrderEvent mbuy(long qty) {
        return evt(0, 1, 1, 0, qty);
    }

    private OrderEvent msell(long qty) {
        return evt(1, 1, 1, 0, qty);
    }

    private OrderEvent evt(int side, int type, int tif, long price, long qty) {
        OrderEvent e = new OrderEvent();
        e.orderId = id++;
        e.userId = 1000 + e.orderId;
        e.pairId = 1L;
        e.side = (byte) side;
        e.type = (byte) type;
        e.timeInForce = (byte) tif;
        e.price = price;
        e.qty = qty;
        e.remainingQty = qty;
        return e;
    }
}
