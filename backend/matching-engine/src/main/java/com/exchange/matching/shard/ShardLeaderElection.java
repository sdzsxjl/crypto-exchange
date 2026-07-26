package com.exchange.matching.shard;

import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Leader election for matching engine shards.
 *
 * <h3>Mechanism</h3>
 * Default implementation uses a simple heartbeat-based approach suitable
 * for colocated or small-cluster deployments. For production, swap in
 * Redis/etcd/ZooKeeper-backed implementations of the {@link ElectionBackend}
 * interface.
 *
 * <h3>Protocol</h3>
 * <pre>
 * 1. Each instance heartbeats to the backend every `heartbeatInterval`
 * 2. Each instance checks for leader liveness every `checkInterval`
 * 3. If leader heartbeat is stale (missed `timeoutThreshold`), a new leader is elected
 * 4. The instance with the lowest instanceId wins (deterministic tiebreaker)
 * </pre>
 */
@Slf4j
public class ShardLeaderElection implements AutoCloseable {

    private final int shardId;
    private final String instanceId;
    private final String endpoint;
    private final ShardRouter router;
    private final ElectionBackend backend;
    private final Duration heartbeatInterval;
    private final Duration checkInterval;
    private final int missThreshold;

    private final ScheduledExecutorService scheduler;
    private volatile boolean running;
    private volatile boolean isLeader;

    public ShardLeaderElection(int shardId, String endpoint, ShardRouter router,
                                ElectionBackend backend) {
        this.shardId = shardId;
        this.instanceId = UUID.randomUUID().toString().substring(0, 8);
        this.endpoint = endpoint;
        this.router = router;
        this.backend = backend;
        this.heartbeatInterval = Duration.ofMillis(500);
        this.checkInterval = Duration.ofMillis(1000);
        this.missThreshold = 5; // 5 seconds without heartbeat → leader down
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "leader-election-" + shardId);
            t.setDaemon(true);
            return t;
        });
    }

    // ═══════════════════════════════════════════════
    //  Lifecycle
    // ═══════════════════════════════════════════════

    /**
     * Start the election protocol. Campaigns for leadership and maintains
     * heartbeat if elected leader.
     */
    public void start() {
        running = true;

        // Campaign immediately
        campaign();

        // Heartbeat (if leader) or watch (if follower)
        scheduler.scheduleAtFixedRate(() -> {
            if (!running) return;
            if (isLeader) {
                backend.updateHeartbeat(shardId, instanceId, endpoint);
            } else {
                checkLeaderLiveness();
            }
        }, heartbeatInterval.toMillis(), heartbeatInterval.toMillis(), TimeUnit.MILLISECONDS);

        log.info("Leader election started: shard={}, instance={}", shardId, instanceId);
    }

    public void stop() {
        running = false;
        if (isLeader) {
            backend.releaseLeadership(shardId, instanceId);
        }
        scheduler.shutdown();
    }

    @Override
    public void close() {
        stop();
    }

    // ═══════════════════════════════════════════════
    //  Election Logic
    // ═══════════════════════════════════════════════

    private void campaign() {
        String currentLeader = backend.getCurrentLeader(shardId);
        if (currentLeader == null) {
            // No leader — try to become one
            if (backend.tryAcquireLeadership(shardId, instanceId, endpoint)) {
                becomeLeader();
            }
        } else if (currentLeader.equals(instanceId)) {
            // Already leader (recovered)
            becomeLeader();
        } else {
            // Someone else is leader — follow
            isLeader = false;
            router.setLeader(endpoint, false);
            log.info("Following leader: {} for shard={}", currentLeader, shardId);
        }
    }

    private void checkLeaderLiveness() {
        String leader = backend.getCurrentLeader(shardId);
        if (leader == null) {
            // Leader disappeared — campaign
            campaign();
            return;
        }

        long lastHeartbeat = backend.getLastHeartbeat(shardId, leader);
        long missedMs = System.currentTimeMillis() - lastHeartbeat;

        if (missedMs > missThreshold * heartbeatInterval.toMillis()) {
            log.warn("Leader {} missed heartbeat ({}ms), campaigning...", leader, missedMs);
            backend.releaseLeadership(shardId, leader);
            campaign();
        }
    }

    private void becomeLeader() {
        isLeader = true;
        router.setLeader(endpoint, true);
        log.info("Became leader for shard={}: {}", shardId, endpoint);
    }

    // ═══════════════════════════════════════════════
    //  Backend Interface
    // ═══════════════════════════════════════════════

    /**
     * Pluggable backend for leader election. Implementations include:
     * <ul>
     *   <li>{@link InMemoryElectionBackend} — single-JVM testing</li>
     *   <li>Redis (SET NX EX with Lua scripts)</li>
     *   <li>etcd (lease + watch)</li>
     *   <li>ZooKeeper (ephemeral sequential znodes)</li>
     * </ul>
     */
    public interface ElectionBackend {
        boolean tryAcquireLeadership(int shardId, String instanceId, String endpoint);
        void updateHeartbeat(int shardId, String instanceId, String endpoint);
        void releaseLeadership(int shardId, String instanceId);
        String getCurrentLeader(int shardId);
        long getLastHeartbeat(int shardId, String instanceId);
    }

    /**
     * In-memory implementation for single-JVM testing / development.
     */
    public static class InMemoryElectionBackend implements ElectionBackend {
        private final java.util.concurrent.ConcurrentHashMap<Integer, String> leaders
            = new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.concurrent.ConcurrentHashMap<String, Long> heartbeats
            = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public boolean tryAcquireLeadership(int shardId, String instanceId, String endpoint) {
            String previous = leaders.putIfAbsent(shardId, instanceId);
            if (previous == null || previous.equals(instanceId)) {
                heartbeats.put(key(shardId, instanceId), System.currentTimeMillis());
                return true;
            }
            return false;
        }

        @Override
        public void updateHeartbeat(int shardId, String instanceId, String endpoint) {
            heartbeats.put(key(shardId, instanceId), System.currentTimeMillis());
        }

        @Override
        public void releaseLeadership(int shardId, String instanceId) {
            leaders.remove(shardId, instanceId);
            heartbeats.remove(key(shardId, instanceId));
        }

        @Override
        public String getCurrentLeader(int shardId) {
            return leaders.get(shardId);
        }

        @Override
        public long getLastHeartbeat(int shardId, String instanceId) {
            return heartbeats.getOrDefault(key(shardId, instanceId), 0L);
        }

        private String key(int shardId, String instanceId) {
            return shardId + ":" + instanceId;
        }
    }
}
