# 加密货币交易所 — 技术架构文档

## 1. 整体架构

```
┌──────────────┐     ┌──────────────┐     ┌──────────────┐
│  React SPA   │     │  Open API    │     │  管理后台    │
│  :3000       │     │  REST + WS   │     │  Admin SPA   │
└──────┬───────┘     └──────┬───────┘     └──────┬───────┘
       │                    │                    │
       └────────────────────┼────────────────────┘
                            │
                   ┌────────▼────────┐
                   │  API Gateway    │
                   │  :8080          │
                   │  Spring Cloud   │
                   │  Gateway + CORS │
                   └───┬──┬──┬──┬───┘
           ┌───────────┘  │  │  └───────────┐
           │              │  │              │
    ┌──────▼──────┐ ┌─────▼──▼─────┐ ┌──────▼──────┐
    │ user-service│ │wallet-service│ │ spot-trading│
    │ :8081       │ │ :8082        │ │ :8084       │
    │ 认证/注册   │ │ 充提/余额    │ │ 下单/撤单   │
    │ JWT/2FA     │ │ HD钱包/乐观锁│ │ 校验/费率   │
    └──────┬──────┘ └──────┬───────┘ └──┬────┬─────┘
           │               │            │    │
           │        ┌──────▼───────┐    │    │ HTTP调用
           │        │ Kafka        │    │    │
           │        │ 充值事件     │    │    │
           │        └──────────────┘    │    │
           │                           │    │
    ┌──────▼───────────────────────────▼────▼─────┐
    │              matching-engine :8083           │
    │  ┌──────────────────────────────────────┐   │
    │  │  MatchingEngine (交易对管理器)       │   │
    │  │  ┌──────────┐  ┌──────────┐        │   │
    │  │  │ BTCUSDT  │  │ ETHUSDT  │  ...   │   │
    │  │  │ OrderBook│  │ OrderBook│        │   │
    │  │  └──────────┘  └──────────┘        │   │
    │  └──────────────────────────────────────┘   │
    │  ↓ 每笔成交通知                              │
    │  ┌──────────────────────────────────────┐   │
    │  │  TradeListener → Kafka/K线/结算      │   │
    │  └──────────────────────────────────────┘   │
    └─────────────────────────────────────────────┘
           │                    │
    ┌──────▼──────┐    ┌───────▼──────┐
    │market-data  │    │contract-tr.  │
    │ :8085       │    │ :8088        │
    │ K线/Ticker  │    │ 永续合约     │
    │ WebSocket   │    │ 爆仓引擎     │
    └─────────────┘    └──────────────┘
```

## 2. 撮合引擎详解 (MatchingEngine)

### 2.1 类结构

```
MatchingEngine (交易对管理器)
 ├── ConcurrentHashMap<Long, OrderBook>  # pairId → 订单簿
 ├── ConcurrentHashMap<String, Long>    # symbol → pairId
 ├── List<TradeListener>                # 成交监听器
 │
 ├── initOrderBook()    # 初始化交易对订单簿
 ├── placeOrder()       # ★ 核心: 提交订单到撮合引擎
 ├── cancelOrder()      # 撤单
 ├── getBestBid/Ask()   # 查询最优买卖价
 └── getDepth()         # 获取深度快照

OrderBook (单个交易对的订单簿)
 ├── TreeMap<BigDecimal, PriceLevel> bids  # 买方(降序)
 ├── TreeMap<BigDecimal, PriceLevel> asks  # 卖方(升序)
 ├── Map<String, Order> orderIndex         # O(1)撤单索引
 ├── ReentrantLock lock                    # 逐对锁
 │
 ├── processOrder()    # ★ 处理新订单(限价/市价)
 ├── cancelOrder()     # 撤单
 ├── matchLimitOrder() # 限价单匹配算法
 ├── matchMarketOrder()# 市价单匹配算法
 └── matchAtLevel()    # 单价格层级的FIFO匹配

PriceLevel (单个价位的订单队列)
 ├── LinkedList<Order>  # FIFO队列
 └── BigDecimal totalQty
```

### 2.2 核心数据流: placeOrder()

```
placeOrder(order)
  │
  ├─ 1. 查找 OrderBook
  │     getOrderBook(pairId, symbol)
  │     ├── 优先用 pairId 查找
  │     └── 降级用 symbol 查找
  │     └── 未找到 → order.status = REJECTED, return []
  │
  ├─ 2. 提交到 OrderBook (加 per-pair 锁)
  │     book.processOrder(order)
  │     │
  │     ├── type == LIMIT ?
  │     │   └── matchLimitOrder(taker, trades)
  │     │       ├── taker.isBuy() ?
  │     │       │   ├── 遍历 asks (升序, 最低卖价优先)
  │     │       │   │   └── price > taker.price ? break
  │     │       │   │   └── matchAtLevel(taker, level, price, trades)
  │     │       │   │       └── 逐笔FIFO: oldest maker first
  │     │       │   │       └── maker filled → remove from book + orderIndex
  │     │       │   │       └── taker filled → 停止匹配
  │     │       │   │
  │     │       │   └── taker.remaining > 0 && GTC ?
  │     │       │       └── addToBook(taker, bids)
  │     │       │       └── status = NEW or PARTIALLY_FILLED
  │     │       │
  │     │       └── taker.isSell() ? (对称逻辑, 遍历 bids 降序)
  │     │
  │     └── type == MARKET ?
  │         └── matchMarketOrder(taker, trades)
  │             └── 遍历所有对手单, 不做价格检查
  │             └── 不添加到订单簿 (IOC行为)
  │             └── updateTakerStatus(taker)
  │
  ├─ 3. 通知成交监听器
  │     for each trade → notifyTradeListeners(trade)
  │     └── Kafka publish "trade.fill"
  │     └── market-data update (Ticker/Kline)
  │     └── settlement update (余额交割)
  │
  └─ 4. return trades
```

### 2.3 匹配算法: 价格时间优先 (Price-Time Priority)

```
限价买单 @43000, 数量1 BTC:
  卖盘:
    PriceLevel@43100: [s1:0.5, s2:0.3]  ← 最低卖价,先匹配s1(older)
    PriceLevel@43200: [s3:1.0]
    PriceLevel@43300: [s4:2.0]

  43000 < 43100 → break (没有可匹配的卖单)
  → 订单进入买盘

市价卖单 0.6 BTC:
  买盘:
    PriceLevel@43000: [b1:0.5, b2:1.0] ← 最高买价

  先匹配 b1(older): trade 0.5 BTC @43000 → b1 filled
  再匹配 b2: trade 0.1 BTC @43000 → b2 PARTIALLY_FILLED
  seller 0.6 全部成交 → FILLED
```

### 2.4 并发模型

```
MatchingEngine (无锁, ConcurrentHashMap)
  │
  ├── initOrderBook() → ConcurrentHashMap.computeIfAbsent()
  │   线程安全创建订单簿
  │
  └── placeOrder(order)
      └── OrderBook.processOrder(order)
          └── lock.lock()  ← ★ per-pair ReentrantLock
              │ 同一交易对串行化, 不同交易对可并行
              │
              ├── match → modify bids/asks trees
              ├── emit trades
              └── lock.unlock()
```

### 2.5 性能指标

| 指标 | 目标值 | 实现方式 |
|------|--------|---------|
| 匹配延迟 P50 | <100μs | 纯内存TreeMap, 无IO |
| 匹配延迟 P99 | <500μs | per-pair锁粒度 |
| 单对吞吐 | 100K TPS | Red-Black Tree O(log N) |
| 多对扩展 | 线性扩展 | 交易对独立锁 |
| 故障恢复 | WAL回放 | Chronicle Queue |

## 3. 完整交易链路

```
POST /api/v1/spot/order  {symbol:"BTCUSDT", side:"BUY", type:"LIMIT", price:43000, qty:1}
  │
  ▼
spot-trading: OrderService.placeOrder()
  ├── 1. 校验: 交易对是否存在 + 状态 + 参数合法性
  ├── 2. 冻结余额: WalletBalanceManager.freezeBalance()
  │     买单冻结 USDT, 卖单冻结 BTC
  ├── 3. 保存订单: orderRepository.save(order)
  │
  ├── 4. 发送撮合引擎: matchingClient.placeOrder(orderRequest)
  │     HTTP POST /internal/matching/order → matching-engine:8083
  │     │
  │     ▼
  │   matching-engine: MatchingEngine.placeOrder()
  │     ├── 查找/验证 OrderBook
  │     ├── OrderBook.processOrder()  ← 加锁匹配
  │     └── 返回 List<Trade>
  │
  ├── 5. 结算成交: settlementService.settleTrades(order, pair, result)
  │     ├── 更新订单状态 (FILLED/PARTIALLY_FILLED/REJECTED)
  │     ├── per trade:
  │     │   ├── 计算手续费 (maker 0.1%, taker 0.1%)
  │     │   ├── Maker: 支付报价币 / 收取基准币
  │     │   ├── Taker: 支付基准币 / 收取报价币
  │     │   └── WalletBalanceManager 扣款/入账
  │     └── 解冻未成交部分
  │
  └── 6. 返回订单状态
```

## 4. 模块依赖关系

```
contract-trading ──┐
wallet-service ────┤
user-service ──────┼── all depend on → common
admin-service ─────┤
gateway ───────────┘

spot-trading ──HTTP──▶ matching-engine
contract-trading ──HTTP──▶ matching-engine
spot-trading ──► WalletBalanceManager (本地余额)
matching-engine ──Kafka──▶ market-data (成交→K线更新)
blockchain-scanner ──Kafka──▶ wallet-service (充值→入账)
```

## 5. 数据库核心表

```
users ───┬── user_sessions
         ├── user_kyc_documents
         ├── wallets
         ├── deposit_addresses
         ├── deposits
         ├── withdrawals
         ├── orders
         ├── trades
         ├── contract_positions
         └── contract_orders

currencies ───┬── wallets
              ├── deposits
              └── trading_pairs

trading_pairs ─── orders + trades + klines
contracts ─── contract_positions + contract_orders
```

## 6. 部署架构

```
docker-compose up -d
  ├── postgres:5432          # 主数据库
  ├── redis:6379             # 缓存/会话/限流
  ├── kafka:9092             # 消息队列 (KRaft模式)
  └── frontend:3000          # React开发服务器

单独启动 (开发):
  mvn spring-boot:run -pl user-service     # :8081
  mvn spring-boot:run -pl wallet-service   # :8082
  mvn spring-boot:run -pl matching-engine  # :8083
  mvn spring-boot:run -pl spot-trading     # :8084
  mvn spring-boot:run -pl market-data      # :8085
  mvn spring-boot:run -pl admin-service    # :8086
  mvn spring-boot:run -pl blockchain-scanner # :8087
  mvn spring-boot:run -pl contract-trading # :8088
  npm run dev                               # :3000
```

## 7. API 路由表 (via Gateway :8080)

| 路径 | 目标服务 | 说明 |
|------|---------|------|
| `/api/v1/account/**` | user-service:8081 | 认证相关 |
| `/api/v1/wallet/**` | wallet-service:8082 | 钱包相关 |
| `/api/v1/spot/**` | spot-trading:8084 | 现货交易 |
| `/api/v1/contract/**` | contract-trading:8088 | 合约交易 |
| `/api/v1/market/**` | market-data:8085 | 行情数据 |
| `/api/admin/**` | admin-service:8086 | 管理后台 |
| `/ws/public` | market-data:8085 | WebSocket公共行情 |
| `/ws/private` | market-data:8085 | WebSocket私有推送 |
