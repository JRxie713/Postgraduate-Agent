# 第 5 组模块说明：择校、政策与实时热度分析

> 分支：`codex/school-analytics`
> 组员 5 独立模块；除首页入口外只新增本模块文件，未修改 `App.vue`、`package.json`、`application.yml`、`docs/sql/kaoyan.sql`。首页 `HomeView.vue` 只加了 import、左侧菜单「智能择校」按钮和对应 `<section>`。

## 1. 模块边界

本模块负责三块业务，共用一条「埋点 → 日志 → 消息队列 → 流式计算」链路：

1. **择校**：条件筛选、规则化冲稳保推荐、上岸概率区间、风险提示、院校横向对比；
2. **政策**：政策列表（复用 `policy_notice`）、按院校 / 地区 / 政策类型订阅；
3. **实时热度**：埋点采集、结构化日志、Kafka 异步聚合、Redis 排行榜与趋势、用户实时画像、埋点日志动态配置。

不做的事情：不读取第 1/2/3/4 组的会话、题库、模考、面试数据；不新增第三方前端依赖。

## 2. 文件清单

### 后端（`backend/src/main/java/com/demo/scaffoldbackend`）

```
schoolanalytics/
├── controller/
│   ├── SchoolAnalyticsController.java      # /api/school 下的推荐、对比、埋点、热度、日志配置
│   └── SchoolSubscriptionController.java   # /api/policies 政策与订阅
├── service/
│   ├── SchoolRecommendService.java         # 规则化冲稳保 + 对比
│   ├── SchoolBehaviorService.java          # 埋点接入：校验 → 配置 → 日志 → Kafka
│   ├── EventLogConfigService.java          # 日志开关/采样率/级别 + log4j2 热更新
│   ├── HeatAggregatorService.java          # 5 秒微批流式计算 → Redis + MySQL
│   ├── SchoolHeatQueryService.java         # 排行 / 趋势 / 画像查询
│   └── SchoolSubscriptionService.java      # 政策查询与订阅
├── kafka/
│   ├── SchoolBehaviorEvent.java            # 消息体
│   ├── SchoolBehaviorProducer.java         # Topic: school-behavior-events
│   └── SchoolHeatStreamConsumer.java       # 消费组: school-analytics-stream
├── config/SchoolAnalyticsKafkaConfig.java  # 独立注册主题，不动公共 KafkaTopicConfig
├── dto / vo / entity                       # 请求、响应、表实体
└── support/
    ├── BehaviorEventLogWriter.java         # 结构化 JSON 日志（logger: SCHOOL_BEHAVIOR_EVENT）
    └── SchoolCatalog.java                  # 院校层次/地区字典
```

Mapper 放在公共 `mapper` 包（`SchoolBehaviorEventMapper`、`SchoolHeatStatMapper`、`SchoolSubscriptionMapper`、`EventLogConfigMapper`），因为 `MybatisPlusConfig` 的 `@MapperScan` 只扫这个包；都是新增文件，不改动已有 Mapper。

### 前端

```
frontend/src/features/school-analytics/
├── SchoolAnalyticsPage.vue   # 入口，四个 Tab
├── api.js / track.js
└── panels/ RecommendPanel.vue、ComparePanel.vue、PolicyPanel.vue、HeatPanel.vue
```

### SQL 与文档

- `docs/sql/modules/05-school-analytics.sql`：4 张新表 + 25 条示例院校 + 7 条默认埋点配置；
- 本文档：`docs/school-analytics.md`。

## 3. 数据流

```
前端埋点（track.js）
  → POST /api/school/events
  → SchoolBehaviorService
       ├─ 读 event_log_config：enabled / sample_rate / log_level
       ├─ 输出结构化 JSON 日志（SLF4J + log4j2，logger=SCHOOL_BEHAVIOR_EVENT）
       └─ 投递 Kafka：school-behavior-events（key=院校名，保证同校顺序）
  → SchoolHeatStreamConsumer（消费组 school-analytics-stream）
       └─ 内存窗口累加（按院校、按用户）
  → HeatAggregatorService 每 5 秒刷出
       ├─ MySQL：school_behavior_event 按 event_id 幂等落库，school_heat_stat 小时合并
       └─ Redis：今日 ZSet 热度榜、小时 Hash 明细、分钟桶趋势、地区 ZSet、用户画像 Hash/ZSet
  → 看板接口读取 Redis / DB
```

为什么是 5 秒微批：埋点是高频弱一致写入，逐条写 Redis/MySQL 会放大 IO；先内存合并再批量刷出，既降写放大，也让「同校同小时」的统计可以按小时表累加。刷出失败时整批窗口会放回内存，下个 5 秒重试，Kafka 位点只在 MySQL 事务提交后确认。事件表用 `event_id` 唯一索引做消费幂等：位点提交失败后 Kafka 重放同一批事件时，重复事件不重复计数。

## 4. 表设计

| 表 | 作用 | 关键约束 |
|---|---|---|
| `school_behavior_event` | 每条埋点明细，消费端异步落库 | 唯一键 `event_id`、`idx_school_time`、`idx_user_time` |
| `school_heat_stat` | 院校 + 小时聚合 | 唯一键 `(school_name, stat_hour)` |
| `school_subscription` | 院校/地区/政策类型订阅 | 唯一键 `(user_id, subscribe_type, target_key, notice_type)` |
| `event_log_config` | 埋点开关、采样率、日志级别 | 唯一键 `event_type` |

示例院校走 `INSERT IGNORE` + 固定 ID（9001~9025），不会和其他组的自增 ID 冲突，也可重复执行。

## 5. Redis Key 设计

| Key | 类型 | 说明 | 过期 |
|---|---|---|---|
| `school:analytics:heat:{yyyy-MM-dd}` | ZSet | 今日院校热度榜 | 7 天 |
| `school:analytics:stat:{yyyy-MM-dd-HH}` | Hash | 小时明细（VIEW/FAVORITE/...），按事件时间归小时 | 48 小时 |
| `school:analytics:daily:VIEW:{date}` 等 | Hash | 日汇总，排行榜明细直读 | 7 天 |
| `school:analytics:trend:{school}:{date}` | Hash | 分钟桶 → 增量 JSON | 3 天 |
| `school:analytics:region:{date}` | ZSet | 地区热度 | 7 天 |
| `school:analytics:user:counters:{userId}:{date}` | Hash | 用户行为计数 | 2 天 |
| `school:analytics:user:schools:{userId}:{date}` | ZSet | 用户院校兴趣分 | 2 天 |

## 6. 接口清单

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/school/options` | 院校下拉（可按院校名搜索） |
| POST | `/api/school/recommend` | 冲稳保推荐 |
| POST | `/api/school/compare` | 院校横向对比（≤6 所） |
| POST | `/api/school/events` | 埋点上报，返回 queued / sampled_out / disabled |
| GET | `/api/school/heat/ranking` | 今日热度排行 |
| GET | `/api/school/heat/regions` | 地区热度 |
| GET | `/api/school/heat/trend?school=&minutes=` | 分钟级趋势 |
| GET | `/api/school/heat/profile/{userId}` | 实时行为画像（仅本人或管理员） |
| GET | `/api/school/heat/runtime` | 消费组、已消费事件数（仅 ADMIN） |
| GET / PUT | `/api/school/event-log-config` | 埋点配置查询 / 修改（仅 ADMIN，立即生效） |
| GET | `/api/policies?noticeType=` | 政策列表 |
| GET / POST / DELETE | `/api/policies/subscriptions` | 订阅查询 / 新增 / 取消（userId 强制取登录态） |

## 7. 推荐规则

1. `gap = 预估分 - 往年复试线`；
2. `adjusted = gap - (报录比 - 1) * 1.5`：报录比每高 1，相当于吃掉 1.5 分；
3. 按风险偏好平移：保守 `-4`、激进 `+4`；
4. 分档：`adjusted ≥ 12` 保、`2 ≤ adjusted < 12` 稳、`-8 ≤ adjusted < 2` 冲、其余「不建议」；
5. 概率区间：`base = clamp(0.5 + adjusted/40, 0.05, 0.95)`，展示 `base ± 0.08`；
6. 理由与风险由分数差、报录比、招生人数、院校层次、今日热度共同生成。

热度只影响「扎堆风险」提示，不改变分档，避免热点把推荐算歪。

## 8. 动态日志配置

- `event_log_config` 每行控制一类事件；
- 接入层先查内存缓存（60 秒兜底刷新），`enabled=false` 或采样率 0 时直接丢弃，既不写日志也不进 Kafka；
- 每类事件使用独立子 logger：`SCHOOL_BEHAVIOR_EVENT.VIEW`、`.SEARCH`……配置变更时对各自的 logger 调 `Configurator.setLevel`，调 DEBUG/OFF 只影响该类事件，不会互相覆盖；
- 结构化日志是一行 JSON，字段固定（logType / eventId / userId / eventType / school / weight / eventTime …），方便后续 Filebeat 采集。

项目日志实现是 Log4j2（`log4j2.xml`），不是 Logback，所以这里用 Log4j2 的 Configurator 而不是 Spring 的 LoggingSystem。

## 8.1 鉴权与可靠性

- 埋点、推荐、对比、订阅接口里的 `userId` 一律由后端从 JWT 登录态解析，普通用户传别人的 ID 会被覆盖；
- 画像只能查本人，订阅只能查/删本人；`heat/runtime` 与 `event-log-config` 标注 `@PreAuthorize("hasRole('ADMIN')")`；
- Kafka 消费端关闭 `enable.auto.commit`，使用 `MANUAL_IMMEDIATE`；事件进入 5 秒内存窗口，MySQL 事务提交成功后才 `ack`；
- 刷出前原子交换窗口，避免消费线程与刷出线程互相覆盖；MySQL 失败整批回放重试，Redis 失败只告警（MySQL 已持久化）；
- 消费幂等：`school_behavior_event.event_id` 唯一索引 + `INSERT IGNORE`，重放事件被识别后从内存聚合中扣除，`school_heat_stat` 与 Redis 热度不会翻倍；
- 用户画像只存在 Redis，MySQL 事务提交后即 ack，进程崩溃可能丢失最后 5 秒尚未刷出的画像增量；画像属于可重建缓存，原始事件已在 `school_behavior_event`，可按事件表重算，不影响 MySQL 热度统计。
- Kafka 配置隔离：本组只暴露自己的 `schoolAnalyticsKafkaListenerContainerFactory`，不声明全局 `ConsumerFactory` Bean，Boot 默认工厂继续留给打卡、旧热度两个 Consumer，避免把 `auto.commit=false` 扩散到其它模块。

## 9. 运行步骤

1. **建表**：`mysql -u root -p kaoyan < docs/sql/modules/05-school-analytics.sql`；
2. **中间件**：Redis 6379、Kafka 9092 可用（项目原有 Docker 编排即可）；
3. **后端**：`cd backend && ./mvnw spring-boot:run`，启动日志里应能看到主题 `school-behavior-events` 注册；
4. **前端**：`cd frontend && npm install && npm run dev`，登录后点左侧菜单「智能择校」即可进入（页面已挂到首页）；
5. **验证**：进入模块，浏览 / 收藏 / 对比几所院校，等 5~10 秒刷新热度看板；管理员账号可额外看到埋点开关。

## 10. 验收对照

| 分工文档验收点 | 实现 |
|---|---|
| 浏览、收藏或对比后，Kafka 消费完成能看到热度排行 / 趋势变化 | `POST /api/school/events` → Kafka → 5 秒刷出 → `heat/ranking`、`heat/trend` |
| 管理员修改埋点开关后，对应事件不再进入统计 | `PUT /api/school/event-log-config` 关闭 VIEW 后，事件返回 `disabled`，不进 Kafka，Redis 不增长 |
| 冲稳保推荐 + 风险提示 | `POST /api/school/recommend` 返回 rush/steady/safe + reasons/risks |
| 政策列表与订阅 | `/api/policies`、`/api/policies/subscriptions` |
| 结构化操作日志 | `SCHOOL_BEHAVIOR_EVENT` logger 输出 JSON 行 |
| 日志配置表支持开关/采样率/级别 | `event_log_config` + 运行时热更新 |

## 11. 前端埋点口径

| 事件 | 触发位置 |
|---|---|
| VIEW | 择校结果点「浏览详情」 |
| SEARCH | 提交择校条件 |
| FAVORITE / UNFAVORITE | 收藏 / 取消收藏院校 |
| COMPARE | 加入对比、点击「开始对比」 |
| POLICY_CLICK | 点击政策标题 |
| STAY | 详情弹窗关闭、模块页面卸载（keepalive 上报） |

## 12. 冲突控制

- 只新增 `schoolanalytics` 包、4 个 Mapper、`features/school-analytics` 目录、1 个 SQL 文件、本文档；
- 未修改公共 `KafkaTopicConfig`（独立 `SchoolAnalyticsKafkaConfig` 注册主题）；
- 未修改 `SchoolController` / `PolicyController`，新接口走独立控制器与子路径；
- 提交时按目录精确暂存，不使用 `git add .`。

