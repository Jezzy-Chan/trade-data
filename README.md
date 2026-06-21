# Trade Data

A 股日线行情数据同步模块 —— 从多个财经数据源（东方财富、腾讯、新浪、网易）采集 A 股 K 线数据，经过清洗校验后持久化至 PostgreSQL。

## 技术栈

| 类别 | 技术 |
|------|------|
| 语言 | Java 17 |
| 框架 | Spring Boot 3.3.6 |
| 构建 | Maven |
| 数据库 | PostgreSQL |
| ORM | Spring Data JPA |
| 响应式 HTTP | Spring WebFlux (Reactor Netty) |
| 容错 | Resilience4j (重试) |

## 架构概览

项目采用 **六边形架构（端口-适配器）** 风格，按 `domain` / `application` / `infrastructure` / `interfaces` 分层：

```
trade-data
├── domain                    # 领域模型（纯 Java record/enum，无框架依赖）
│   └── model
│       ├── StockCode            # 股票代码（归一化 6 位数字）
│       ├── DailyMarketData      # 日线行情数据
│       ├── StandardKLine        # 标准 K 线记录
│       ├── MarketDataTask       # 数据采集任务
│       ├── TaskStatus           # 任务状态机
│       ├── KLineInterval        # K 线周期（日线/1分钟/5分钟/Tick）
│       ├── DirtyKLineRecord     # 脏数据记录
│       └── KLineValidationResult # 校验结果
│
├── application               # 应用服务层（业务流程编排）
│   ├── port/out              #   输出端口接口
│   │   ├── HistoricalMarketDataPort   # 历史数据获取端口
│   │   ├── RealtimeMarketDataPort     # 实时数据获取端口
│   │   ├── DailyMarketDataRepositoryPort  # 日线仓库端口
│   │   ├── KLineTaskFetcher           # K 线任务拉取端口
│   │   ├── KLineBatchSink             # K 线批量写入端口
│   │   ├── MarketDataTaskStateStore   # 任务状态存储端口
│   │   └── DeadLetterQueue            # 死信队列端口
│   └── service
│       ├── StockMarketSyncService          # 实时日线同步服务
│       ├── HistoricalMarketDataBackfillService # 历史数据回填服务
│       └── MarketDataTaskCoordinator       # 任务调度协调器
│
├── infrastructure            # 基础设施层（端口实现）
│   ├── marketdata
│   │   ├── CompositeHistoricalMarketDataGateway  # 历史数据组合网关（多源故障转移）
│   │   ├── CompositeRealtimeMarketDataGateway    # 实时数据组合网关（多源故障转移）
│   │   ├── provider
│   │   │   ├── EastmoneyHistorical/RealtimeMarketDataProvider  # 东方财富
│   │   │   ├── TencentHistorical/RealtimeMarketDataProvider    # 腾讯
│   │   │   ├── SinaHistorical/RealtimeMarketDataProvider       # 新浪
│   │   │   └── NeteaseHistorical/RealtimeMarketDataProvider    # 网易
│   │   └── MarketDataProviderSupport              # 公共编码/解码工具
│   ├── http
│   │   └── ResilientApiClient                     # 弹性 HTTP 客户端（限流+并发+重试）
│   ├── wash
│   │   ├── DataWashInterceptor                    # 数据清洗拦截器
│   │   ├── KLineValidator                         # K 线校验器（价格范围/涨跌幅）
│   │   └── DefaultASharePriceLimitRule            # A 股涨跌停规则（主板10%/创业板20%/北交所30%）
│   └── persistence
│       ├── jpa
│       │   ├── DailyMarketDataJpaEntity           # 日线实体
│       │   ├── JpaDailyMarketDataRepositoryAdapter # 日线 JPA 适配器
│       │   ├── task/                              # 任务状态 JPA 实现
│       │   └── deadletter/                        # 死信队列 JPA 实现
│       └── jdbc
│           └── BatchKLineRepository               # K 线批量入库（异步队列 + JDBC batch）
│
├── interfaces                # 接口层（应用入口）
│   └── runner
│       ├── StockMarketSyncRunner              # 实时同步启动器
│       └── HistoricalMarketDataBackfillRunner # 历史回填启动器
│
└── resources
    └── application.yml                        # 应用配置
```

## 核心功能

### 1. 实时日线同步

通过 `StockMarketSyncRunner` 触发，从实时数据源获取最新日线数据并 upsert 到数据库：

```bash
java -jar trade-data.jar --market.realtime-sync.enabled=true --market.realtime-sync.stock-code=600519
```

### 2. 历史数据回填

通过 `HistoricalMarketDataBackfillRunner` 触发，多线程并发从多个数据源拉取历史 K 线：

```bash
java -jar trade-data.jar \
  --market.history-backfill.enabled=true \
  --market.history-backfill.start-date=2025-01-01 \
  --market.history-backfill.thread-count=10 \
  --market.history-backfill.only-missing=true
```

支持 `print-only=true` 仅预览匹配的股票列表。

### 3. 任务调度协调

`MarketDataTaskCoordinator` 管理基于 `MarketDataTask` 的采集任务生命周期：

- **种子生成**：按股票代码 × 日期 × 周期批量创建任务
- **并发执行**：通过 Reactor `flatMap(maxConcurrency)` 并发拉取
- **状态管理**：PENDING → RUNNING → SUCCESS / FAILED
- **数据清洗**：通过 `DataWashInterceptor` 校验后写入
- **死信队列**：不合格数据持久化到 `dirty_kline_record` 表

## 数据源策略

历史数据和实时数据各自有一个 **组合网关（Composite Gateway）**，内部按 `@Order` 排序遍历多个 Provider，遇到第一个返回有效数据的源即返回，实现 **故障自动切换（failover）**：

| 优先级 | 数据源 | 说明 |
|--------|--------|------|
| 10 | 东方财富 | K 线 API（push2his） |
| 10 | 腾讯 | 实时行情 API |
| 20+ | 新浪 | 备用数据源 |
| 20+ | 网易 | 备用数据源 |

每个数据源可通过 `application.yml` 独立启用/禁用：

```yaml
market:
  data-source:
    eastmoney:
      enabled: true
    tencent:
      enabled: true
    sina:
      enabled: true
    netease:
      enabled: true
```

## HTTP 客户端弹性设计

`ResilientApiClient` 内置三层防护：

| 机制 | 实现 | 默认值 |
|------|------|--------|
| **QPS 限流** | 平滑令牌桶（SmoothTokenBucket） | 50 QPS |
| **并发控制** | 异步信号量（AsyncSemaphore） | 128 |
| **重试** | Resilience4j 指数退避 + Jitter | 最多 5 次，200ms~5s |

对 429（限流）和 504（网关超时）自动重试，其他 5xx 视为不可重试错误。

## 数据清洗

`DataWashInterceptor` 对每条 K 线进行校验：

1. **价格合理性**：最高价 ≥ 最低价，开盘价/收盘价在 [最低价, 最高价] 区间
2. **非负校验**：成交量、成交额、换手率不可为负
3. **涨跌停规则**：根据股票代码前缀判断所属板块，校验涨跌幅是否超过 A 股限制
   - 主板（60/00）：10%
   - 创业板（30）/科创板（68）：20%
   - 北交所（4/8/9）：30%
   - 允许 0.5% 的容差
4. **死信记录**：校验失败的数据写入 `dirty_kline_record` 表，保留原始 payload

## 批量写入

`BatchKLineRepository` 使用 **异步队列 + 后台刷新线程** 模式：

- 数据先入 `LinkedBlockingQueue`（容量 20 万）
- 后台线程按 `flushSize`（1000 条）或 `flushInterval`（200ms）批量 flush
- 使用 JDBC `PreparedStatement.addBatch()` + 事务提交
- 对 `standard_kline_data` 表执行 `ON CONFLICT DO UPDATE`（幂等 upsert）

## 数据库表结构

### standard_kline_data

标准 K 线数据表（JDBC batch upsert）：

```sql
CREATE TABLE standard_kline_data (
    id BIGSERIAL PRIMARY KEY,
    stock_code VARCHAR(20) NOT NULL,
    stock_name VARCHAR(50),
    trade_date DATE NOT NULL,
    kline_interval VARCHAR(20) NOT NULL,
    open_price NUMERIC(10, 2) NOT NULL,
    close_price NUMERIC(10, 2) NOT NULL,
    high_price NUMERIC(10, 2) NOT NULL,
    low_price NUMERIC(10, 2) NOT NULL,
    volume NUMERIC(20, 4),
    turnover_amount NUMERIC(20, 4),
    turnover_rate NUMERIC(10, 4),
    source VARCHAR(64),
    received_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);

CREATE UNIQUE INDEX uk_standard_kline_data_scope
    ON standard_kline_data (stock_code, trade_date, kline_interval);
```

### daily_market_data / market_data_task / dirty_kline_record

通过 JPA 管理的表，分别存储日线数据、采集任务状态和脏数据记录。

## 配置项

所有关键参数均可通过环境变量覆盖：

| 环境变量 | 说明 | 默认值 |
|----------|------|--------|
| `POSTGRES_URL` | 数据库连接 URL | `jdbc:postgresql://192.168.16.100:5432/quant-trade` |
| `POSTGRES_USER` | 数据库用户名 | `postgres` |
| `POSTGRES_PASSWORD` | 数据库密码 | *(空)* |
| `MARKET_API_MAX_QPS` | API 最大 QPS | 50 |
| `MARKET_API_MAX_CONCURRENCY` | API 最大并发数 | 128 |
| `MARKET_API_CONNECT_TIMEOUT_MS` | 连接超时 | 3000ms |
| `MARKET_API_RESPONSE_TIMEOUT_MS` | 响应超时 | 10000ms |
| `MARKET_API_RETRY_MAX_ATTEMPTS` | 最大重试次数 | 5 |
| `MARKET_BATCH_QUEUE_CAPACITY` | 批量队列容量 | 200000 |
| `MARKET_BATCH_FLUSH_SIZE` | 批量刷新条数 | 1000 |
| `MARKET_BATCH_FLUSH_INTERVAL_MS` | 批量刷新间隔 | 200ms |

## 构建与运行

```bash
# 构建
mvn clean package -DskipTests

# 运行
java -jar target/trade-data-0.0.1-SNAPSHOT.jar

# 运行测试
mvn test
```
