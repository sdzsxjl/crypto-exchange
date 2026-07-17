package com.exchange.matching;

import com.exchange.matching.engine.MatchingEngine;
import com.exchange.matching.model.Order;
import com.exchange.matching.model.Trade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end trading flow test using the real matching engine.
 *
 * Demonstrates the complete order lifecycle:
 *   Maker places limit order → Taker fills via market order → Trades generated
 *
 * Simplified balance tracking is done manually to verify the full
 * financial settlement logic.
 */
@DisplayName("端到端交易流程测试")
class EndToEndFlowTest {

    private MatchingEngine engine;

    // Simulated user balances (in-memory)
    private BigDecimal aliceUsdt = new BigDecimal("100000");
    private BigDecimal aliceBtc = new BigDecimal("10");
    private BigDecimal bobUsdt = new BigDecimal("100000");
    private BigDecimal bobBtc = new BigDecimal("10");

    @BeforeEach
    void setUp() {
        engine = new MatchingEngine();
        engine.initOrderBook(1L, "BTCUSDT", 2, 5);
    }

    @Test
    @DisplayName("完整交易: 限价买单 + 市价卖单 → 撮合成功")
    void testLimitBuyVsMarketSell() {
        // === Alice: LIMIT BUY 1 BTC @ 43000 USDT ===
        Order aliceOrder = Order.builder()
                .orderId("alice_001").userId(1001L).pairId(1L).symbol("BTCUSDT")
                .side(Order.OrderSide.BUY).type(Order.OrderType.LIMIT)
                .price(new BigDecimal("43000")).originalQty(new BigDecimal("1"))
                .remainingQty(new BigDecimal("1")).executedQty(BigDecimal.ZERO)
                .executedQuote(BigDecimal.ZERO).status(Order.OrderStatus.NEW)
                .timeInForce(Order.TimeInForce.GTC)
                .createdAt(java.time.Instant.now()).build();

        List<Trade> round1 = engine.placeOrder(aliceOrder);
        assertTrue(round1.isEmpty(), "无对手单，不应成交");
        assertEquals(Order.OrderStatus.NEW, aliceOrder.getStatus());

        // === Bob: MARKET SELL 0.5 BTC → should fill against Alice ===
        Order bobOrder = Order.builder()
                .orderId("bob_001").userId(1002L).pairId(1L).symbol("BTCUSDT")
                .side(Order.OrderSide.SELL).type(Order.OrderType.MARKET)
                .originalQty(new BigDecimal("0.5")).remainingQty(new BigDecimal("0.5"))
                .executedQty(BigDecimal.ZERO).executedQuote(BigDecimal.ZERO)
                .status(Order.OrderStatus.NEW).timeInForce(Order.TimeInForce.IOC)
                .createdAt(java.time.Instant.now()).build();

        List<Trade> round2 = engine.placeOrder(bobOrder);

        // === Verify: 1 trade, Alice=maker, Bob=taker ===
        assertEquals(1, round2.size(), "应产生1笔成交");
        Trade trade = round2.get(0);

        assertEquals("alice_001", trade.getMakerOrderId());
        assertEquals("bob_001", trade.getTakerOrderId());
        assertEquals(new BigDecimal("43000"), trade.getPrice());
        assertEquals(new BigDecimal("0.5"), trade.getQty());
        assertEquals(0, trade.getQuoteAmount().compareTo(new BigDecimal("21500")), "成交额=21500");
        assertTrue(trade.isBuyerMaker());

        // === Verify order states ===
        assertEquals(Order.OrderStatus.PARTIALLY_FILLED, aliceOrder.getStatus());
        assertEquals(0, aliceOrder.getRemainingQty().compareTo(new BigDecimal("0.5")), "Alice 剩余0.5 BTC");
        assertEquals(Order.OrderStatus.FILLED, bobOrder.getStatus());
        assertTrue(bobOrder.getRemainingQty().compareTo(BigDecimal.ZERO) == 0, "Bob 全部成交");

        // === Simulate settlement (balance changes only) ===
        BigDecimal makerFeeRate = new BigDecimal("0.001");
        BigDecimal takerFeeRate = new BigDecimal("0.001");

        // Alice (buyer/maker): pays USDT, receives BTC (minus maker fee)
        BigDecimal makerFee = trade.getQty().multiply(makerFeeRate);
        aliceBtc = aliceBtc.add(trade.getQty().subtract(makerFee));
        aliceUsdt = aliceUsdt.subtract(trade.getQuoteAmount());

        // Bob (seller/taker): pays BTC, receives USDT (minus taker fee)
        BigDecimal takerFeeQuote = trade.getQuoteAmount().multiply(takerFeeRate);
        bobUsdt = bobUsdt.add(trade.getQuoteAmount().subtract(takerFeeQuote));
        bobBtc = bobBtc.subtract(trade.getQty());

        // === Final balance assertions ===
        assertEquals(new BigDecimal("78500.00"), aliceUsdt.setScale(2), "Alice 最终USDT余额");
        assertEquals(new BigDecimal("10.4995"), aliceBtc.setScale(4), "Alice 最终BTC余额");
        assertEquals(new BigDecimal("121478.5"), bobUsdt.setScale(1), "Bob 最终USDT余额");
        assertEquals(new BigDecimal("9.5"), bobBtc.setScale(1), "Bob 最终BTC余额");

        System.out.println("\n========== 完整交易流程验证通过 ==========");
        System.out.println("Alice: LIMIT BUY  1 BTC @ 43000 USDT → 成交 0.5 BTC");
        System.out.println("Bob:   MARKET SELL 0.5 BTC             → 全部成交");
    }

    @Test
    @DisplayName("多层级撮合: 多个限价单在不同价位被市价单吃掉")
    void testMultiLevelMatching() {
        // Three sell orders at different prices
        Order sell1 = makeOrder("s1", 1001L, Order.OrderSide.SELL, Order.OrderType.LIMIT,
                43100, "1", Order.TimeInForce.GTC);
        Order sell2 = makeOrder("s2", 1002L, Order.OrderSide.SELL, Order.OrderType.LIMIT,
                43200, "2", Order.TimeInForce.GTC);
        Order sell3 = makeOrder("s3", 1003L, Order.OrderSide.SELL, Order.OrderType.LIMIT,
                43300, "3", Order.TimeInForce.GTC);

        engine.placeOrder(sell1);
        engine.placeOrder(sell2);
        engine.placeOrder(sell3);

        // Market buy 4 BTC — should eat s1(1), s2(2), s3(1 partial)
        Order buyOrder = makeOrder("b1", 2001L, Order.OrderSide.BUY, Order.OrderType.MARKET,
                null, "4", Order.TimeInForce.IOC);

        List<Trade> trades = engine.placeOrder(buyOrder);

        assertEquals(3, trades.size(), "应产生3笔成交");
        assertEquals(new BigDecimal("43100"), trades.get(0).getPrice());
        assertEquals(new BigDecimal("1"), trades.get(0).getQty());
        assertEquals(new BigDecimal("43200"), trades.get(1).getPrice());
        assertEquals(new BigDecimal("2"), trades.get(1).getQty());
        assertEquals(new BigDecimal("43300"), trades.get(2).getPrice());
        assertEquals(new BigDecimal("1"), trades.get(2).getQty(), "s3仅成交1个");

        assertEquals(Order.OrderStatus.FILLED, sell1.getStatus());
        assertEquals(Order.OrderStatus.FILLED, sell2.getStatus());
        assertEquals(Order.OrderStatus.PARTIALLY_FILLED, sell3.getStatus());
        assertEquals(new BigDecimal("2"), sell3.getRemainingQty(), "s3剩余2 BTC");
        assertEquals(Order.OrderStatus.FILLED, buyOrder.getStatus());

        System.out.println("\n========== 多层撮合测试通过 ==========");
        System.out.println("卖1@43100×1 → 全部成交");
        System.out.println("卖2@43200×2 → 全部成交");
        System.out.println("卖3@43300×3 → 成交1, 剩余2");
    }

    private Order makeOrder(String id, long userId, Order.OrderSide side,
                            Order.OrderType type, Integer price, String qty,
                            Order.TimeInForce tif) {
        BigDecimal q = new BigDecimal(qty);
        return Order.builder()
                .orderId(id).userId(userId).pairId(1L).symbol("BTCUSDT")
                .side(side).type(type)
                .price(price != null ? BigDecimal.valueOf(price) : null)
                .originalQty(q).remainingQty(q)
                .executedQty(BigDecimal.ZERO).executedQuote(BigDecimal.ZERO)
                .status(Order.OrderStatus.NEW).timeInForce(tif)
                .createdAt(java.time.Instant.now()).build();
    }
}
