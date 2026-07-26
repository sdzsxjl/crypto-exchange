package com.exchange.matching.shard;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Consistent-hash-based shard router.
 *
 * <h3>Design</h3>
 * <pre>
 * ring: 0 ─────────────────────────────── 65535
 *          │         │         │
 *          ▼         ▼         ▼
 *       engine-a  engine-b  engine-c
 *
 * hash(symbol) % 65536 → virtual node on ring
 *                     → nearest physical instance (clockwise walk)
 * </pre>
 *
 * Hot pairs bypass the ring — they are pinned to specific instances.
 *
 * <h3>Usage</h3>
 * <pre>{@code
 * ShardRouter router = new ShardRouter(3, 3); // 3 shards, 3 replicas each
 * router.setHotPairs(Set.of("BTCUSDT"));
 * router.registerInstance("engine-a:9090", 0, true);  // shard 0, isLeader
 * router.registerInstance("engine-b:9090", 0, false); // shard 0, standby
 *
 * String target = router.route("BTCUSDT"); // → hot pair → always leader
 * String target = router.route("DOGEUSDT"); // → hash-based
 * }</pre>
 */
@Slf4j
public class ShardRouter {

    private static final int RING_SIZE = 65536; // 2^16 virtual nodes
    private static final int VIRTUAL_NODES_PER_INSTANCE = 128;

    private final int totalShards;
    private final int replicasPerShard;

    // Consistent hash ring: virtualNode → instance endpoint
    private final String[] ring = new String[RING_SIZE];

    // Instance registry: endpoint → InstanceInfo
    private final Map<String, InstanceInfo> instances = new ConcurrentHashMap<>();

    // Hot pair pinning: symbol → endpoint
    private final Map<String, String> hotPairRoutes = new ConcurrentHashMap<>();

    @Getter private Set<String> hotPairs = Set.of();

    public ShardRouter(int totalShards, int replicasPerShard) {
        this.totalShards = totalShards;
        this.replicasPerShard = replicasPerShard;
    }

    // ═══════════════════════════════════════════════
    //  Configuration
    // ═══════════════════════════════════════════════

    public void setHotPairs(Set<String> symbols) {
        this.hotPairs = Set.copyOf(symbols);
    }

    /**
     * Register an instance on the consistent hash ring.
     *
     * @param endpoint  e.g. "engine-a:9090"
     * @param shardId   which shard this instance belongs to
     * @param isLeader  true if this is the leader for the shard
     */
    public void registerInstance(String endpoint, int shardId, boolean isLeader) {
        InstanceInfo info = new InstanceInfo(endpoint, shardId, isLeader);
        instances.put(endpoint, info);

        // Place virtual nodes on the ring
        for (int i = 0; i < VIRTUAL_NODES_PER_INSTANCE; i++) {
            int hash = hash(endpoint + "#" + i) % RING_SIZE;
            // Find next free slot (simple linear probe)
            while (ring[hash] != null) {
                hash = (hash + 1) % RING_SIZE;
            }
            ring[hash] = endpoint;
        }

        log.info("Instance registered: {} shard={} leader={}, vnodes={}",
                  endpoint, shardId, isLeader, VIRTUAL_NODES_PER_INSTANCE);
    }

    public void unregisterInstance(String endpoint) {
        instances.remove(endpoint);
        // Remove from ring (lazy: routing checks instance map)
        for (int i = 0; i < RING_SIZE; i++) {
            if (endpoint.equals(ring[i])) ring[i] = null;
        }
    }

    // ═══════════════════════════════════════════════
    //  Routing
    // ═══════════════════════════════════════════════

    /**
     * Route a symbol to its target instance. Returns the leader endpoint
     * for the shard that owns this symbol.
     */
    public String route(String symbol) {
        // Hot pair: return the pinned leader
        String hotRoute = hotPairRoutes.get(symbol);
        if (hotRoute != null) return hotRoute;

        // Hash-based routing
        int hash = hash(symbol) % RING_SIZE;

        // Walk clockwise to find nearest instance
        for (int i = 0; i < RING_SIZE; i++) {
            int pos = (hash + i) % RING_SIZE;
            String endpoint = ring[pos];
            if (endpoint != null && instances.containsKey(endpoint)) {
                InstanceInfo info = instances.get(endpoint);
                if (info.isLeader) return endpoint;
            }
        }

        return null; // no available instance
    }

    /**
     * Pin a hot pair to its current leader.
     */
    public void pinHotPair(String symbol) {
        String leader = route(symbol);
        if (leader != null) {
            hotPairRoutes.put(symbol, leader);
            log.info("Hot pair pinned: {} → {}", symbol, leader);
        }
    }

    /**
     * Get all instances in a shard.
     */
    public List<InstanceInfo> getShardInstances(int shardId) {
        return instances.values().stream()
            .filter(i -> i.shardId == shardId)
            .toList();
    }

    /**
     * Get the leader for a shard.
     */
    public InstanceInfo getLeader(int shardId) {
        return instances.values().stream()
            .filter(i -> i.shardId == shardId && i.isLeader)
            .findFirst().orElse(null);
    }

    /**
     * Update leader status (called by leader election).
     */
    public void setLeader(String endpoint, boolean isLeader) {
        InstanceInfo info = instances.get(endpoint);
        if (info != null) {
            info.isLeader = isLeader;
            log.info("Leader status: {} leader={}", endpoint, isLeader);

            // Re-pin hot pairs if leader changed
            if (isLeader) {
                for (String symbol : hotPairs) {
                    int shard = hash(symbol) % totalShards;
                    if (shard == info.shardId) {
                        hotPairRoutes.put(symbol, endpoint);
                    }
                }
            }
        }
    }

    // ═══════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════

    private int hash(String key) {
        // FNV-1a hash (fast, good distribution)
        int h = 0x811c9dc5;
        for (int i = 0; i < key.length(); i++) {
            h ^= key.charAt(i);
            h *= 0x01000193;
        }
        return h & 0x7fffffff; // positive only
    }

    // ═══════════════════════════════════════════════
    //  Types
    // ═══════════════════════════════════════════════

    public static class InstanceInfo {
        public final String endpoint;
        public final int shardId;
        public volatile boolean isLeader;

        InstanceInfo(String endpoint, int shardId, boolean isLeader) {
            this.endpoint = endpoint;
            this.shardId = shardId;
            this.isLeader = isLeader;
        }
    }
}
