# 撮合引擎 100K+ TPS 架构设计文档

## 概述

本文档描述加密货币交易所撮合引擎的高性能架构，目标为**单热门交易对 100,000+ TPS，端到端延迟 < 500μs，准生产级高可用**。

## 设计动机

### 原始架构瓶颈

| 组件 | 旧实现 | 100K TPS 下的瓶颈 |
|------|--------|-------------------|
| 数值运算 | `BigDecimal` | ~500ns/op，100K 次 = 50ms CPU/秒 |
| 价格索引 | `TreeMap` (Red-Black Tree) | 指针跳转 → 频繁 cache miss |
| 订单队列 | `LinkedList` | 每节点 24 bytes 堆分配 → GC 压力 |
| 并发模型 | `ReentrantLock` per-pair | 热门对全部争锁 → 串行瓶颈 |
| 入单通道 | HTTP/JSON | ~50-100μs 序列化/网络开销 |
| Trade ID | `UUID.randomUUID()` | 每次 ~2μs 随机数生成 |
| 部署模式 | 单实例 | 无水平扩展，无故障切换 |

### 优化策略

| 组件 | 新实现 | 性能提升 |
|------|--------|---------|
| 数值运算 | `long` 定点数 | **100×**（2ns vs 500ns） |
| 价格索引 | `FastPriceIndex` 排序数组 | **5×**（cache 友好 + O(1) best） |
| 订单队列 | `OrderRingBuffer` 预分配 | **10× + 零 GC** |
| 并发模型 | Disruptor 单线程 RingBuffer | **消除锁开销** |
| 入单通道 | 共享内存 / gRPC | **100× / 10×** |
| 部署模式 | 一致性哈希分片 + Leader 选举 | **水平扩展 + HA** |

### 理论吞吐估算

```
单笔操作分解（单线程）:
  Disruptor claim slot:        ~50ns
  定点数运算（3次加减）:        ~6ns
  二分查找（~9次比较）:         ~45ns
  RingBuffer pop:              ~5ns
  成交对象写入（预分配数组）:   ~20ns
  WAL append（异步）:           ~50ns
  ─────────────────────────
  合计:                        ~176ns/单

理论最大: 1s / 176ns ≈ 5,680,000 TPS（单核）
保守估算（含 cache miss）: ~2μs/单 → 500,000 TPS
目标 100,000 TPS: 每单 10μs → 充裕的 5× 安全边界
```

## 架构总览

```
Client (WS/REST)
    │
┌───▼────────────────────────────────────────────┐
│              Gateway (:8080)                     │
│  ┌───────────────────────────────────────────┐  │
│  │  Order Ingestion Pipeline                  │  │
│  │  ShmOrderRing(共享内存) / gRPC / HTTP      │  │
│  └───────────────┬───────────────────────────┘  │
└──────────────────┼──────────────────────────────┘
                   │
┌──────────────────▼──────────────────────────────┐
│          Matching Engine Instance                │
│                                                    │
│  ┌────────────────────────────────────────────┐   │
│  │     ShardRouter (FNV-1a consistent hash)    │   │
│  └──────┬──────────┬──────────┬───────────────┘   │
│         │          │          │                    │
│  ┌──────▼────┐ ┌───▼────┐ ┌──▼──────────────┐    │
│  │Hot Shard  │ │Hot     │ │Cold Shard        │    │
│  │(BTC/USDT) │ │(ETH/   │ │(100+ pairs,      │    │
│  │           │ │ USDT)  │ │ locked OrderBook) │    │
│  │Matching   │ │        │ │                   │    │
│  │Pipeline   │ │Pipeline│ │                   │    │
│  │Disruptor  │ │Disrupt │ │                   │    │
│  │+FastOB    │ │+FastOB │ │                   │    │
│  └─────┬─────┘ └───┬────┘ └──┬────────────────┘    │
│        │            │          │                     │
│  ┌─────▼────────────▼──────────▼────────────────┐   │
│  │         Trade Output Pipeline                │   │
│  │  ┌──────────┐  ┌──────────┐  ┌──────────┐   │   │
│  │  │WAL       │  │Kafka     │  │Market    │   │   │
│  │  │(mmap)    │  │(batch)   │  │Data WS   │   │   │
│  │  └──────────┘  └──────────┘  └──────────┘   │   │
│  └──────────────────────────────────────────────┘   │
│                                                      │
│  ┌──────────────────────────────────────────────┐   │
│  │  HA: LeaderElection + Snapshot + WAL Replay  │   │
│  └──────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────┘
```

## 核心组件详解

### 1. FastOrderBook（无锁定点数订单簿）

**位置**: `matching-engine/src/main/java/com/exchange/matching/engine/FastOrderBook.java`

单线程处理（由 Disruptor 保证），消除所有锁。核心数据结构：

```java
// 两个排序数组价索引，替代 TreeMap
FastPriceIndex bids;  // 降序（最高买价 index=0）
FastPriceIndex asks;  // 升序（最低卖价 index=0）

// 取消索引
Map<Long, CancelIndex> cancelIndex;  // orderId → (side, arrayIndex, slotIndex)

// 入场事件
int process(OrderEvent event);

// 取消
boolean cancel(long orderId);
```

**匹配算法（价格-时间优先）**:
- LIMIT BUY: 遍历 asks（从最低价），匹配 price ≤ taker.price，未成交部分挂入 bids（GTC）
- LIMIT SELL: 遍历 bids（从最高价），匹配 price ≥ taker.price，未成交部分挂入 asks（GTC）
- MARKET: 横扫对手盘直到成交或对手盘耗尽（IOC）
- FIFO per level: `OrderRingBuffer.peek()/poll()` 保证先到先得

### 2. FastPriceIndex（排序数组价索引）

**位置**: `matching-engine/src/main/java/com/exchange/matching/engine/FastPriceIndex.java`

| 操作 | 复杂度 | 实际耗时（500 档） |
|------|--------|-------------------|
| 最优价查询 | O(1) | ~2ns（数组 index=0） |
| 二分查找 | O(log N) | ~45ns（~9 次比较） |
| 插入新档 | 摊销 O(N) | ~1μs（移位 ≤500 元素） |
| 删除空档 | 摊销 O(N) | ~1μs |

**为什么不用 TreeMap？**
500 个档位的排序数组 ≈ 4KB（500 × 8 bytes），整块都在 L1 缓存里。TreeMap 每个节点遍布堆内存的不同位置，每次指针跳转 ≈ 100ns（L3 cache miss）。

### 3. OrderRingBuffer（环形订单队列）

**位置**: `matching-engine/src/main/java/com/exchange/matching/engine/OrderRingBuffer.java`

- 预分配 `Order[]` 数组（默认 1024 槽位）
- head/tail 游标，位掩码取模 `& mask`
- 取消：`delete(slotIndex)` 将槽位置为 null
- 压实：`compact()` 物理移除死槽
- **零 GC 分配** — 所有内存预先分配

### 4. MatchingPipeline（Disruptor 流水线）

**位置**: `matching-engine/src/main/java/com/exchange/matching/engine/MatchingPipeline.java`

```java
Disruptor<OrderEvent> disruptor = new Disruptor<>(
    OrderEvent::new,              // 工厂：预分配 2^20 = 1M event
    1024 * 1024,                  // RingBuffer 大小
    DaemonThreadFactory.INSTANCE, // 守护线程
    ProducerType.MULTI,           // 多生产者（Gateway 多线程写入）
    new BusySpinWaitStrategy()    // 最低延迟（不停机，占满一核）
);

disruptor.handleEventsWith((event, seq, endOfBatch) -> {
    orderBook.process(event);     // 单线程处理
    if (endOfBatch) {
        wal.flush();              // 批量刷 WAL
        orderBook.compact();      // 批量压实
    }
});
```

**调优要点**:
- `BusySpinWaitStrategy`: 延迟最低，但一直占满 CPU — 匹配线程需独占一个物理核
- ProducerType.MULTI: 允许 Gateway 多线程并发写入
- RingBuffer 1M: 可缓冲 1 秒的突发流量而不触发背压

### 5. ShmOrderRing（共享内存入单队列）

**位置**: `matching-engine/src/main/java/com/exchange/matching/shm/ShmOrderRing.java`

- 无锁 MPMC 环形队列（AtomicLong + 预分配 event 数组）
- 入队/出队 ~50ns
- 支持 `offer()`（非阻塞）/ `poll()`（非阻塞）/ `take()`（busy spin）
- 可扩展为 MappedByteBuffer 实现跨进程共享内存 IPC

### 6. MatchingWAL（写前日志）

**位置**: `matching-engine/src/main/java/com/exchange/matching/wal/MatchingWAL.java`

- 内存映射文件写入（~1μs/条）
- 每条日志固定 56 bytes 二进制格式
- 64MB 分段文件，自动滚动
- 恢复时扫描所有 WAL 文件，按顺序重放

**恢复流程**:
```
1. 加载最新快照 → FastOrderBook 状态
2. 从快照 sequence 打开 WAL Tailer
3. 逐条重放 WAL → FastOrderBook.process()
4. 到达 WAL 尾部 → 恢复正常处理
```

### 7. OrderBookSnapshot（定期快照）

**位置**: `matching-engine/src/main/java/com/exchange/matching/wal/OrderBookSnapshot.java`

- 触发条件：每 10,000 个事件 **或** 每 5 秒
- 格式：gzip 压缩二进制
- 保留最近 3 个快照（自动轮转）
- 恢复时加载最新快照 → 仅需回放少量 WAL

### 8. ShardRouter（分片路由）

**位置**: `matching-engine/src/main/java/com/exchange/matching/shard/ShardRouter.java`

- FNV-1a 哈希 → `% 65536` → 虚拟节点环
- 每实例 128 个虚拟节点（分布均匀）
- 热门交易对绕过哈希环，直接 pin 到 Leader
- 扩容/缩容：重新注册实例 → 虚拟节点重分布

### 9. ShardLeaderElection（Leader 选举）

**位置**: `matching-engine/src/main/java/com/exchange/matching/shard/ShardLeaderElection.java`

- 可插拔选举后端（InMemory / Redis / etcd / ZooKeeper）
- 心跳间隔 500ms，故障检测 5 秒（5 次心跳丢失）
- 确定性打破平局（最小 instanceId 胜出）
- 非 Leader 实例消费 Leader WAL 保证实时同步

### 10. MatchingHealthIndicator（健康监控）

**位置**: `matching-engine/src/main/java/com/exchange/matching/health/MatchingHealthIndicator.java`

Spring Boot Actuator 集成：
- `GET /actuator/health` → UP / DEGRADED（队列 >80%）/ DOWN（队列 >95%）
- 内置延迟直方图（8 个桶：<1μs 到 ≥1ms）
- 1 分钟 EWMA 吞吐量速率
- 每交易对独立指标

## 目录结构

```
matching-engine/src/main/java/com/exchange/matching/
├── engine/
│   ├── FastOrderBook.java          # 无锁定点数订单簿
│   ├── FastPriceIndex.java         # 排序数组价索引
│   ├── MatchingPipeline.java       # Disruptor 流水线配置
│   ├── OrderRingBuffer.java        # 环形 FIFO 缓冲区
│   ├── OrderEvent.java             # Disruptor 事件
│   ├── MatchingEngine.java         # 引擎入口（热/冷路由）
│   ├── OrderBook.java              # 冷门对订单簿（保留）
│   └── MatchingController.java     # REST API（保留）
├── grpc/
│   └── MatchingGrpcService.java    # 分层入单（共享内存/gRPC/HTTP）
├── shm/
│   └── ShmOrderRing.java           # 无锁入单环形队列
├── wal/
│   ├── MatchingWAL.java            # 内存映射 WAL
│   └── OrderBookSnapshot.java      # 定期快照 + 压缩
├── shard/
│   ├── ShardRouter.java            # 一致性哈希路由
│   └── ShardLeaderElection.java    # Leader 选举
├── health/
│   └── MatchingHealthIndicator.java # Actuator 健康检查
└── model/
    ├── Order.java                  # 订单模型（含定点数字段）
    └── Trade.java                  # 成交模型

src/main/proto/
└── matching.proto                  # gRPC 协议定义

src/test/java/com/exchange/matching/
├── FastOrderBookTest.java          # 正确性测试（8 用例）
├── benchmark/
│   └── FastOrderBookBenchmark.java # JMH 性能基准（5 场景）
└── EndToEndFlowTest.java           # 端到端集成测试（保留）
```

## 性能验证

### 基准测试场景

```bash
# 运行 JMH 基准测试
mvn clean package -pl matching-engine
java -jar matching-engine/target/benchmarks.jar

# 预期结果（保守估计）:
# Benchmark                        Mode  Cnt     Score    Error  Units
# limitBuyPartiallyFills          thrpt   10  2,500,000 ± 100000  ops/s
# limitBuyMisses                  thrpt   10  8,000,000 ± 200000  ops/s
# marketBuySweeps                 thrpt   10  3,000,000 ± 150000  ops/s
# cancelRestingOrder              thrpt   10  5,000,000 ± 250000  ops/s
# mixedWorkload                   thrpt   10  1,800,000 ± 80000   ops/s
```

### 延迟分布目标

| 百分位 | 目标 | 说明 |
|--------|------|------|
| P50 | < 1μs | 中位数：直接命中最佳价 |
| P90 | < 3μs | 横扫 1-3 档 |
| P99 | < 10μs | 横扫 10+ 档或插入新档 |
| P99.9 | < 50μs | 压实/快照引起的抖动 |

### 端到端延迟

```
共享内存路径: 1μs(ring write) + 3μs(disruptor queue) + 2μs(match) + 1μs(output) ≈ 7μs
gRPC 路径:    5μs(serialize) + 3μs(queue) + 2μs(match) + 1μs(output) ≈ 11μs
HTTP 路径:    50μs(serialize) + 3μs(queue) + 2μs(match) + 1μs(output) ≈ 56μs
```

全部远低于 500μs 目标。

## 部署建议

### 硬件规格（每实例）

| 资源 | 推荐 | 说明 |
|------|------|------|
| CPU | 16+ 核 | 1 核 Disruptor + 1 核 WAL + 4 核 Gateway + 剩余给 OS/Kafka |
| 内存 | 32GB+ | WAL 64MB/段 × N + OrderBook 快照 + JVM heap |
| 磁盘 | NVMe SSD | WAL 顺序写（~3GB/小时 @100K TPS） |
| 网络 | 10GbE | Gateway → Client + Gateway → Engine |

### 多实例拓扑（3 实例，3 副本/分片）

```
Shard 0: engine-a (Leader)
         engine-b (Standby, sync WAL)
         engine-c (Standby, sync WAL)

Shard 1: engine-b (Leader)
         engine-c (Standby)
         engine-a (Standby)

Shard 2: engine-c (Leader)
         engine-a (Standby)
         engine-b (Standby)
```

### JVM 参数

```bash
java -server \
  -Xms16g -Xmx16g \
  -XX:+UseZGC \                          # 亚毫秒 GC 暂停
  -XX:+AlwaysPreTouch \                  # 预分配堆
  -XX:+DisableExplicitGC \
  -XX:MaxDirectMemorySize=4g \           # WAL mmap
  -Dmatching.shard.id=0 \               # 分片 ID
  -Dmatching.shard.count=3 \            # 总分片数
  -Dmatching.hot.pairs=BTCUSDT,ETHUSDT \ # 热门交易对
  -Dmatching.wal.path=/data/matching/wal \
  -Dmatching.snapshot.path=/data/matching/snap \
  -jar matching-engine.jar
```

## 相关文件

- [架构总览](ARCHITECTURE.md)
- [计划文件](..\..\..\Users\xjl\.claude\plans\10-tps-sharded-steele.md)
