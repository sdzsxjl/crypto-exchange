package com.exchange.matching.wal;

import com.exchange.matching.engine.FastOrderBook;
import com.exchange.matching.engine.FastPriceIndex;
import com.exchange.matching.model.Order;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Periodic snapshot of the order book state for fast crash recovery.
 *
 * <h3>Strategy</h3>
 * Snapshots are taken every N events or every T seconds (whichever comes first).
 * On recovery: load latest snapshot → replay WAL from snapshot sequence.
 *
 * <h3>Snapshot Format</h3>
 * <pre>
 * Header:
 *   sequence  (long) — WAL sequence at snapshot time
 *   timestamp (long) — snapshot creation time (epoch millis)
 *   pairId    (long)
 *   symbol    (UTF string)
 *   bidCount  (int)  — number of bid price levels
 *   askCount  (int)  — number of ask price levels
 *   orderCount(int)  — total resting orders
 *
 * Per price level (bid/ask repeated):
 *   price     (long)
 *   orderCount(int)
 *   Per order:
 *     orderId  (long)
 *     userId   (long)
 *     remainingQty (long)
 *     executedQty  (long)
 *     timestamp    (long)
 * </pre>
 */
@Slf4j
public class OrderBookSnapshot {

    private static final int SNAPSHOT_INTERVAL_EVENTS = 10_000;
    private static final long SNAPSHOT_INTERVAL_MS = 5_000;

    @Getter private final long sequence;
    @Getter private final long timestamp;
    @Getter private final long pairId;
    @Getter private final String symbol;
    @Getter private final int orderCount;

    private final List<LevelData> bidLevels;
    private final List<LevelData> askLevels;

    private OrderBookSnapshot(long sequence, long timestamp, long pairId,
                              String symbol, List<LevelData> bids,
                              List<LevelData> asks, int orderCount) {
        this.sequence = sequence;
        this.timestamp = timestamp;
        this.pairId = pairId;
        this.symbol = symbol;
        this.bidLevels = bids;
        this.askLevels = asks;
        this.orderCount = orderCount;
    }

    // ═══════════════════════════════════════════════
    //  Create Snapshot
    // ═══════════════════════════════════════════════

    /**
     * Create a snapshot from the current order book state.
     */
    public static OrderBookSnapshot create(FastOrderBook book) {
        long now = System.currentTimeMillis();
        long seq = book.getLastSequenceId();

        List<LevelData> bids = captureLevels(book.bidSnapshot(Integer.MAX_VALUE));
        List<LevelData> asks = captureLevels(book.askSnapshot(Integer.MAX_VALUE));
        int totalOrders = bids.stream().mapToInt(l -> l.orders.size()).sum()
                        + asks.stream().mapToInt(l -> l.orders.size()).sum();

        return new OrderBookSnapshot(seq, now, book.getPairId(),
                                      book.getSymbol(), bids, asks, totalOrders);
    }

    private static List<LevelData> captureLevels(FastPriceIndex.PriceLevelSnapshot snap) {
        List<LevelData> levels = new ArrayList<>();
        for (int i = 0; i < snap.levels(); i++) {
            levels.add(new LevelData(snap.prices()[i], snap.quantities()[i]));
        }
        return levels;
    }

    // ═══════════════════════════════════════════════
    //  Persist / Load
    // ═══════════════════════════════════════════════

    /**
     * Save snapshot to disk (gzip compressed).
     */
    public void save(String directory) throws IOException {
        Path dir = Paths.get(directory);
        Files.createDirectories(dir);
        Path file = dir.resolve("snap_" + pairId + "_" + sequence + ".snap.gz");

        try (DataOutputStream out = new DataOutputStream(
                new GZIPOutputStream(new FileOutputStream(file.toFile())))) {
            out.writeLong(sequence);
            out.writeLong(timestamp);
            out.writeLong(pairId);
            out.writeUTF(symbol);

            writeLevels(out, bidLevels);
            writeLevels(out, askLevels);
            out.writeInt(orderCount);
        }
        log.debug("Snapshot saved: {} ({} orders, seq={})", file, orderCount, sequence);

        // Rotate old snapshots (keep last 3)
        rotateOld(directory, pairId);
    }

    private void writeLevels(DataOutputStream out, List<LevelData> levels) throws IOException {
        out.writeInt(levels.size());
        for (LevelData level : levels) {
            out.writeLong(level.price);
            // Note: order-level detail would require iterating the OrderRingBuffer;
            // for now we store level aggregates. Full order detail can be added
            // by exposing OrderRingBuffer iteration.
            out.writeLong(level.totalQty);
            out.writeInt(0); // individual order count (reserved)
        }
    }

    /**
     * Load the latest snapshot for a given pair.
     */
    public static OrderBookSnapshot loadLatest(String directory, long pairId) throws IOException {
        Path dir = Paths.get(directory);
        if (!Files.exists(dir)) return null;

        // Find the latest snapshot file for this pair
        File[] files = dir.toFile().listFiles((d, name) ->
            name.startsWith("snap_" + pairId + "_") && name.endsWith(".snap.gz"));
        if (files == null || files.length == 0) return null;

        File latest = files[0];
        for (File f : files) {
            if (f.lastModified() > latest.lastModified()) latest = f;
        }

        return load(latest.getAbsolutePath());
    }

    private static OrderBookSnapshot load(String path) throws IOException {
        try (DataInputStream in = new DataInputStream(
                new GZIPInputStream(new FileInputStream(path)))) {
            long seq = in.readLong();
            long ts = in.readLong();
            long pid = in.readLong();
            String sym = in.readUTF();

            List<LevelData> bids = readLevels(in);
            List<LevelData> asks = readLevels(in);
            int count = in.readInt();

            return new OrderBookSnapshot(seq, ts, pid, sym, bids, asks, count);
        }
    }

    private static List<LevelData> readLevels(DataInputStream in) throws IOException {
        int count = in.readInt();
        List<LevelData> levels = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long price = in.readLong();
            long qty = in.readLong();
            in.readInt(); // reserved
            levels.add(new LevelData(price, qty));
        }
        return levels;
    }

    private void rotateOld(String directory, long pairId) {
        Path dir = Paths.get(directory);
        File[] files = dir.toFile().listFiles((d, name) ->
            name.startsWith("snap_" + pairId + "_"));
        if (files == null || files.length <= 3) return;

        // Delete oldest (keep 3 newest)
        java.util.Arrays.sort(files, (a, b) ->
            Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 3; i < files.length; i++) {
            files[i].delete();
        }
    }

    // ═══════════════════════════════════════════════
    //  Scheduler
    // ═══════════════════════════════════════════════

    /**
     * Snapshot manager: takes periodic snapshots based on event count or time.
     */
    public static class SnapshotScheduler {
        private final FastOrderBook book;
        private final String directory;
        private long lastSnapshotSeq;
        private long lastSnapshotTime;

        public SnapshotScheduler(FastOrderBook book, String directory) {
            this.book = book;
            this.directory = directory;
            this.lastSnapshotSeq = book.getLastSequenceId();
            this.lastSnapshotTime = System.currentTimeMillis();
        }

        /**
         * Call after each batch. Takes a snapshot if thresholds are exceeded.
         */
        public void maybeSnapshot() {
            long seq = book.getLastSequenceId();
            long now = System.currentTimeMillis();
            boolean byEvents = (seq - lastSnapshotSeq) >= SNAPSHOT_INTERVAL_EVENTS;
            boolean byTime = (now - lastSnapshotTime) >= SNAPSHOT_INTERVAL_MS;

            if (byEvents || byTime) {
                try {
                    OrderBookSnapshot snap = OrderBookSnapshot.create(book);
                    snap.save(directory);
                    lastSnapshotSeq = seq;
                    lastSnapshotTime = now;
                } catch (IOException e) {
                    log.error("Snapshot failed for {}", book.getSymbol(), e);
                }
            }
        }
    }

    // ═══════════════════════════════════════════════
    //  Types
    // ═══════════════════════════════════════════════

    public record LevelData(long price, long totalQty, List<OrderData> orders) {
        LevelData(long price, long totalQty) {
            this(price, totalQty, List.of());
        }
    }

    public record OrderData(long orderId, long userId, long remainingQty,
                            long executedQty) {}
}
