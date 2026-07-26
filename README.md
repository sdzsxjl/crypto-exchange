# Crypto Exchange — 加密货币交易所

基于 Spring Boot 微服务架构的高性能加密货币交易所，支持现货交易、合约交易，撮合引擎单交易对可达 **100K+ TPS**。

## 技术栈

| 层级 | 技术 |
|------|------|
| 后端框架 | Spring Boot 3.3 + Spring Cloud Gateway |
| 构建工具 | Maven (父工程) + Gradle Kotlin DSL |
| 数据库 | PostgreSQL 16 |
| 缓存 | Redis 7 |
| 消息队列 | Kafka 7.6 (KRaft 模式，无 ZooKeeper) |
| 前端 | React 18 + TypeScript + Vite |
| 状态管理 | Zustand + TanStack React Query |
| UI | TailwindCSS + Lucide React + Framer Motion |
| K线图表 | Lightweight Charts (TradingView) |
| 表单 | React Hook Form + Zod |
| 测试 | Vitest + Playwright |
| 部署 | Docker Compose + K8s |

## 项目结构

```
crypto-exchange/
├── backend/                          # 后端微服务（Spring Boot）
│   ├── gateway/                      # API 网关 (:8080)
│   ├── common/                       # 公共模块（实体、DTO、工具类）
│   ├── user-service/                 # 用户服务 (:8081) — 认证/注册/KYC
│   ├── wallet-service/               # 钱包服务 (:8082) — 充提/余额
│   ├── matching-engine/              # 撮合引擎 (:8083) — 订单匹配核心
│   ├── spot-trading/                 # 现货交易 (:8084) — 下单/撤单/结算
│   ├── market-data/                  # 行情服务 (:8085) — K线/Ticker/WebSocket
│   ├── admin-service/                # 管理后台 (:8086) — 运营管理
│   ├── blockchain-scanner/           # 区块链扫描 (:8087) — 充值检测
│   └── contract-trading/             # 合约交易 (:8088) — 永续合约/爆仓
├── frontend/                         # React 前端 (:3000)
│   └── src/
│       ├── components/               # 通用组件
│       ├── pages/                    # 页面
│       ├── services/                 # API 调用
│       ├── stores/                   # Zustand 状态
│       ├── hooks/                    # 自定义 Hooks
│       ├── types/                    # TypeScript 类型
│       └── utils/                    # 工具函数
├── infrastructure/                   # 部署配置
│   ├── docker-compose.yml            # Docker Compose 编排
│   ├── docker/                       # Dockerfile
│   ├── k8s/                          # Kubernetes 配置
│   └── scripts/                      # 运维脚本
└── docs/                             # 文档
    ├── ARCHITECTURE.md               # 架构文档
    └── matching-engine-100k-tps-design.md  # 撮合引擎设计
```

## 快速开始

### 环境要求

- JDK 21+
- Node.js 20+
- Maven 3.9+
- Docker & Docker Compose

### 1. 启动基础设施

```bash
cd infrastructure
docker-compose up -d postgres redis kafka
```

### 2. 启动后端服务

```bash
cd backend

# 按依赖顺序启动各服务
mvn spring-boot:run -pl user-service      # 用户服务 :8081
mvn spring-boot:run -pl wallet-service    # 钱包服务 :8082
mvn spring-boot:run -pl matching-engine   # 撮合引擎 :8083
mvn spring-boot:run -pl spot-trading      # 现货交易 :8084
mvn spring-boot:run -pl market-data       # 行情服务 :8085
mvn spring-boot:run -pl admin-service     # 管理后台 :8086
mvn spring-boot:run -pl blockchain-scanner # 区块链扫描 :8087
mvn spring-boot:run -pl contract-trading  # 合约交易 :8088
```

### 3. 启动前端

```bash
cd frontend
npm install
npm run dev      # 访问 http://localhost:3000
```

### 4. 一键启动（Docker Compose）

```bash
cd infrastructure
docker-compose up -d
```

## API 概览

所有请求通过 Gateway (`:8080`) 统一入口：

| 路径 | 目标服务 | 说明 |
|------|---------|------|
| `/api/v1/account/**` | user-service | 注册/登录/KYC |
| `/api/v1/wallet/**` | wallet-service | 充提/余额查询 |
| `/api/v1/spot/**` | spot-trading | 现货下单/撤单/历史 |
| `/api/v1/contract/**` | contract-trading | 合约开仓/平仓 |
| `/api/v1/market/**` | market-data | 行情/K线/Ticker |
| `/api/admin/**` | admin-service | 后台管理 |
| `/ws/public` | market-data | WebSocket 公开行情 |
| `/ws/private` | market-data | WebSocket 私有推送 |

## 核心特性

### 撮合引擎

- **价格时间优先**（Price-Time Priority）匹配算法
- 纯内存 `TreeMap` 订单簿，单笔匹配延迟 < 100μs
- Per-pair 细粒度锁，多交易对线性扩展
- 支持限价单（GTC）和市价单（IOC）
- 100K+ TPS 架构（Disruptor RingBuffer + 定点数 + 共享内存）

详见 [撮合引擎 100K+ TPS 设计文档](docs/matching-engine-100k-tps-design.md)

### 完整交易链路

```
下单 → 余额冻结 → 撮合引擎匹配 → 成交结算 → 余额更新 → 行情推送
```

- 同步撮合，下单即返回成交结果
- 异步通知：Kafka → 行情更新 / K线聚合
- Maker/Taker 手续费模型

### 合约交易

- 永续合约（Perpetual Swap）
- 标记价格 / 资金费率
- 自动减仓 + 爆仓引擎
- 多级保证金

### 钱包系统

- HD 钱包地址生成
- 乐观锁余额扣减
- 区块链充值扫描 → Kafka 通知入账

## 架构图

详见 [技术架构文档](docs/ARCHITECTURE.md)

## 运行测试

```bash
# 后端
cd backend
mvn test

# 前端单元测试
cd frontend
npm test

# 前端 E2E 测试
npm run test:e2e
```

## License

MIT
