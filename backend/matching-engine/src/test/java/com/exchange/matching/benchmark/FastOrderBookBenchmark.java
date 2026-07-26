package com.exchange.matching.benchmark;

import com.exchange.matching.engine.FastOrderBook;
import com.exchange.matching.engine.OrderEvent;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.util.concurrent.TimeUnit;

/**
 * JMH micro-benchmarks for {@link FastOrderBook} matching throughput.
 *
 * <h3>Scenarios</h3>
 * <ol>
 *   <li><b>Limit match</b>: order matches against existing liquidity at 5 levels</li>
 *   <li><b>Market sweep</b>: market order sweeps 10 levels then rests</li>
 *   <li><b>Rest only</b>: order misses all asks and rests in bid book</li>
 *   <li><b>Mixed</b>: 60% limit, 30% market, 10% cancel</li>
 * </ol>
 *
 * <h3>Running</h3>
 * <pre>{@code mvn clean package && java -jar target/benchmarks.jar}</pre>
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 10, time = 2, timeUnit = TimeUnit.SECONDS)
@Fork(1)
@State(Scope.Benchmark)
public class FastOrderBookBenchmark {

    // BTC/USDT: priceScale=100 (0.01 tick), qtyScale=1000000 (0.000001 lot)
    private static final long PRICE_SCALE = 100;
    private static final long QTY_SCALE = 1_000_000L;

    private FastOrderBook book;
    private long nextId;

    @Setup(Level.Iteration)
    public void setup() {
        book = new FastOrderBook(1L, "BTCUSDT", PRICE_SCALE, QTY_SCALE);
        nextId = 1;

        // Seed with 10 ask levels (43000.00 – 43001.00, 1 BTC each)
        for (int i = 0; i < 10; i++) {
            long price = 4_300_000L + i; // 43000.00 + i*0.01
            long qty = 1_000_000L;       // 1.000000 BTC
            submitResting(1, price, qty);  // BUY (in bids)
            submitResting(0, price + 100_000L, qty); // SELL @ +1000 USDT (in asks)
        }
    }

    // ── Benchmarks ───────────────────────────────────

    @Benchmark
    public int limitBuyPartiallyFills() {
        // Buy 0.5 BTC @ 44000 → matches 1+ sell levels, partial fill
        OrderEvent e = newEvent(0 /* BUY */, 0 /* LIMIT */, 4_400_000L, 500_000L);
        return book.process(e);
    }

    @Benchmark
    public int limitBuyMisses() {
        // Buy 1 BTC @ 42000 → misses all asks → rests in bid book
        OrderEvent e = newEvent(0, 0, 4_200_000L, 1_000_000L);
        return book.process(e);
    }

    @Benchmark
    public int marketBuySweeps() {
        // Market buy 5 BTC → sweeps all available asks
        OrderEvent e = newEvent(0, 1, 0, 5_000_000L);
        return book.process(e);
    }

    @Benchmark
    public int cancelRestingOrder() {
        // Rest an order, then cancel it
        OrderEvent rest = newEvent(0, 0, 4_200_000L, 1_000_000L);
        book.process(rest);
        return book.cancel(nextId - 1) ? 1 : 0;
    }

    @Benchmark
    public int mixedWorkload() {
        // 60% limit match + 30% market + 10% rest
        int total = 0;
        for (int i = 0; i < 10; i++) {
            long price = 4_300_000L + (i % 100);
            long qty = (i % 3 == 0) ? 5_000_000L : 500_000L;
            int type = (i % 10 < 6) ? 0 : 1; // 60% limit, 40% market
            OrderEvent e = newEvent(i % 2, type, price, qty);
            total += book.process(e);
        }
        return total;
    }

    // ── Helpers ───────────────────────────────────────

    private void submitResting(int side, long price, long qty) {
        OrderEvent e = new OrderEvent();
        e.orderId = nextId++;
        e.userId = 1000 + e.orderId;
        e.pairId = 1L;
        e.side = (byte) side;
        e.type = 0;
        e.timeInForce = 0;
        e.price = price;
        e.qty = qty;
        e.remainingQty = qty;
        book.process(e);
    }

    private OrderEvent newEvent(int side, int type, long price, long qty) {
        OrderEvent e = new OrderEvent();
        e.orderId = nextId++;
        e.userId = 2000 + e.orderId;
        e.pairId = 1L;
        e.side = (byte) side;
        e.type = (byte) type;
        e.timeInForce = (byte) (type == 1 ? 1 : 0); // market=IOC, limit=GTC
        e.price = price;
        e.qty = qty;
        e.remainingQty = qty;
        return e;
    }

    public static void main(String[] args) throws Exception {
        Options opt = new OptionsBuilder()
            .include(FastOrderBookBenchmark.class.getSimpleName())
            .forks(1)
            .warmupIterations(5)
            .measurementIterations(10)
            .build();
        new Runner(opt).run();
    }
}
