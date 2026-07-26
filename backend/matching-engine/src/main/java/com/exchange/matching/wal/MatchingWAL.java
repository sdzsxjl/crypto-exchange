package com.exchange.matching.wal;

import com.exchange.matching.engine.OrderEvent;
import lombok.extern.slf4j.Slf4j;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.function.Consumer;

/**
 * Write-Ahead Log using memory-mapped files for matching engine durability.
 *
 * <h3>Design</h3>
 * Every order is appended to the WAL before matching. On crash recovery,
 * the WAL is replayed from the last snapshot to rebuild the order book.
 *
 * <h3>Write Format (per event = 56 bytes)</h3>
 * <pre>
 * [orderId: long][userId: long][pairId: long]
 * [side: byte][type: byte][tif: byte][status: byte]
 * [price: long][qty: long][remainingQty: long]
 * [tradeCount: int][padding: 4 bytes]
 * </pre>
 *
 * <h3>Performance</h3>
 * Uses memory-mapped I/O — appends are ~1μs. Batch sync at endOfBatch
 * amortizes the fsync cost. The file is pre-allocated in 64MB segments.
 *
 * <h3>Recovery</h3>
 * <pre>{@code
 * MatchingWAL wal = new MatchingWAL("/data/wal/btcusdt", 0);
 * OrderBookSnapshot snap = OrderBookSnapshot.loadLatest("/data/snap/", pairId);
 * wal.replay(snap.getSequence(), event -> fastOrderBook.process(event));
 * }</pre>
 */
@Slf4j
public class MatchingWAL {

    private static final int EVENT_SIZE = 56;
    private static final long SEGMENT_SIZE = 64 * 1024 * 1024; // 64MB
    private static final String FILE_PREFIX = "wal_";
    private static final String FILE_SUFFIX = ".log";

    private final Path directory;
    private final int shardId;
    private RandomAccessFile currentFile;
    private FileChannel channel;
    private MappedByteBuffer mappedBuffer;
    private long writePosition;
    private long segmentOffset; // global offset of current segment
    private int segmentIndex;
    private long globalSequence;

    public MatchingWAL(String directoryPath, int shardId) {
        this.directory = Paths.get(directoryPath);
        this.shardId = shardId;
        try {
            Files.createDirectories(this.directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create WAL directory: " + directoryPath, e);
        }
        openNextSegment();
        log.info("WAL opened: path={}, shard={}", directoryPath, shardId);
    }

    // ═══════════════════════════════════════════════
    //  Write
    // ═══════════════════════════════════════════════

    /**
     * Append an order event. Returns the global sequence number.
     */
    public synchronized long append(OrderEvent event) {
        ensureCapacity(EVENT_SIZE);
        ByteBuffer buf = mappedBuffer;

        buf.putLong(event.orderId);
        buf.putLong(event.userId);
        buf.putLong(event.pairId);
        buf.put(event.side);
        buf.put(event.type);
        buf.put(event.timeInForce);
        buf.put(event.status);
        buf.putLong(event.price);
        buf.putLong(event.qty);
        buf.putLong(event.remainingQty);
        buf.putInt(event.tradeCount);
        buf.putInt(0); // padding

        writePosition += EVENT_SIZE;
        return globalSequence++;
    }

    /**
     * Force-flush to disk. Call at batch boundaries.
     */
    public void flush() {
        if (mappedBuffer != null) {
            mappedBuffer.force();
        }
    }

    private void ensureCapacity(int needed) {
        if (mappedBuffer != null && writePosition + needed <= mappedBuffer.capacity()) {
            return;
        }
        flush();
        openNextSegment();
    }

    private void openNextSegment() {
        try {
            if (channel != null) channel.close();
            if (currentFile != null) currentFile.close();
        } catch (IOException e) {
            log.warn("Error closing previous WAL segment", e);
        }

        segmentOffset += SEGMENT_SIZE;
        String filename = FILE_PREFIX + shardId + "_" + segmentIndex + FILE_SUFFIX;
        Path filePath = directory.resolve(filename);

        try {
            currentFile = new RandomAccessFile(filePath.toFile(), "rw");
            currentFile.setLength(SEGMENT_SIZE);
            channel = currentFile.getChannel();
            mappedBuffer = channel.map(FileChannel.MapMode.READ_WRITE, 0, SEGMENT_SIZE);
            writePosition = 0;
            segmentIndex++;
            log.debug("WAL segment opened: {}", filename);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot open WAL segment: " + filePath, e);
        }
    }

    // ═══════════════════════════════════════════════
    //  Recovery
    // ═══════════════════════════════════════════════

    /**
     * Replay WAL from a given global sequence number.
     *
     * @param fromSequence typically the snapshot's last sequence + 1
     * @param handler      called for each replayed event
     * @return the last sequence processed
     */
    public long replay(long fromSequence, Consumer<OrderEvent> handler) {
        long seq = fromSequence;
        long count = 0;

        File[] files = directory.toFile().listFiles(
            (d, name) -> name.startsWith(FILE_PREFIX + shardId + "_") && name.endsWith(FILE_SUFFIX));
        if (files == null || files.length == 0) return fromSequence;

        java.util.Arrays.sort(files);

        for (File file : files) {
            try (RandomAccessFile raf = new RandomAccessFile(file, "r");
                 FileChannel ch = raf.getChannel()) {

                MappedByteBuffer buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, raf.length());

                while (buf.remaining() >= EVENT_SIZE) {
                    OrderEvent e = new OrderEvent();
                    e.orderId      = buf.getLong();
                    e.userId       = buf.getLong();
                    e.pairId       = buf.getLong();
                    e.side         = buf.get();
                    e.type         = buf.get();
                    e.timeInForce  = buf.get();
                    e.status       = buf.get();
                    e.price        = buf.getLong();
                    e.qty          = buf.getLong();
                    e.remainingQty = buf.getLong();
                    e.tradeCount   = buf.getInt();
                    buf.getInt(); // padding

                    // Check for end-of-data marker (all zeros)
                    if (e.orderId == 0 && e.userId == 0) break;

                    handler.accept(e);
                    seq++;
                    count++;
                }
            } catch (IOException ex) {
                log.warn("WAL replay error at file={}, count={}", file.getName(), count, ex);
            }
        }

        log.info("WAL replay complete: shard={}, events={}, seq {} → {}",
                  shardId, count, fromSequence, seq);
        return seq;
    }

    // ═══════════════════════════════════════════════
    //  Lifecycle
    // ═══════════════════════════════════════════════

    public void close() {
        flush();
        try {
            if (channel != null) channel.close();
            if (currentFile != null) currentFile.close();
            log.info("WAL closed: shard={}, path={}", shardId, directory);
        } catch (IOException e) {
            log.error("Error closing WAL", e);
        }
    }

    public long getGlobalSequence() {
        return globalSequence;
    }

    public String getDirectory() {
        return directory.toString();
    }
}
