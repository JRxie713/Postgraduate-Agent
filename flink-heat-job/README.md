# flink-heat-job · 院校热度旁路作业

智能择校里「热度看板」的数据原本由 Spring 的 `HeatAggregatorService` 每 5 秒微批算出。
本模块是一条**旁路**：用 Flink 再消费一遍同一个 topic，按同样的 5 秒窗口算一遍，
结果写到独立的 `flink:heat:*` 键，前端「运行链路」页把两条链路并排放出来对照。

主链路一行代码都没改，Flink 挂了也不影响原功能。

## 数据流

```
前端 track() → /api/school/events
        │
        ├─ 结构化日志（log4j2 子 logger，JSON 一行）
        │
        └─ Kafka: school-behavior-events（3 分区，key=院校名）
                 │
                 ├─ 主链路：Spring 5s 微批 → MySQL 明细 + Redis school:analytics:*
                 │
                 └─ 旁路：Flink 5s 滚动窗口 → Redis flink:heat:*
```

## 关键设计

| 决策 | 原因 |
|---|---|
| 独立消费组 `school-analytics-flink` | 和主链路 `school-analytics-stream` 互不抢分区 |
| `OffsetsInitializer.latest()` | 旁路只统计上线后的新事件，不回放历史，避免和已有统计重叠 |
| `windowAll` + 单并行度 | 数据量小；窗口结果本身要跨院校汇总，全局窗口一次就能拿到总数 |
| 不依赖 Flink REST 探活 | 作业每 5 秒往 `flink:heat:hb` 写心跳，后端只读 Redis，作业在哪台机器上都行 |
| Redis 前缀 `flink:heat:*` | 和主链路 `school:analytics:*` 分开，能并存对比，不会互相覆盖 |

## Redis 键

| 键 | 类型 | 说明 |
|---|---|---|
| `flink:heat:window:{yyyy-MM-dd HH:mm:ss}` | Hash | `_total` `_events` `_schools` + `s:院校` 分数 + `c:院校` 条数，TTL 30 分钟 |
| `flink:heat:window:index` | ZSet | score=窗口时间戳，后端倒序取最近几批 |
| `flink:heat:processed` | String | 累计处理事件数 |
| `flink:heat:hb` | String | 心跳 `epochMillis|processed|windows`，90 秒过期 |

## 构建

```bash
cd flink-heat-job
mvn clean package -DskipTests
# 产物：target/flink-heat-job.jar（约 17 MB，已含 kafka connector / jedis / jackson）
```

> 注意：本机默认 JDK 是 19，Flink 1.18 镜像里是 17，pom 用 `<release>17</release>` 锁字节码，
> 否则会报 `UnsupportedClassVersionError: class file version 63.0`。

## 运行（WSL Docker）

```bash
# 1. 起集群（host 网络，容器直接共用 WSL 的 127.0.0.1）
docker run -d --name kaoyan-flink-jm --network host \
  -v /mnt/d/Postgraduate-Agent/flink-heat-job/target:/jobs \
  flink:1.18.1-scala_2.12-java17 jobmanager

docker run -d --name kaoyan-flink-tm --network host \
  flink:1.18.1-scala_2.12-java17 taskmanager

# 2. 提交作业
docker exec kaoyan-flink-jm flink run -d -c com.demo.flink.HeatWindowJob \
  /jobs/flink-heat-job.jar \
  --bootstrap 127.0.0.1:9092 --redisHost 127.0.0.1 --window 5

# 3. 查看 / 取消
docker exec kaoyan-flink-jm flink list -r
docker exec kaoyan-flink-jm flink cancel <jobId>
```

Web UI：`http://<WSL IP>:8081`

## 验证

1. 打开前端「智能择校 → 运行链路」，Flink 卡片显示「运行中」，最近心跳在走。
2. 去「择校推荐」里点几所院校的「浏览详情」。
3. 回到「运行链路」：流程条末端开始累加，`Flink 最近窗口` 出现刚点过的院校和分数，
   下面的实时日志出现 `VIEW` 行（事件 ID、院校、脱敏用户）。
4. 对照「Spring 5s 微批」的「本批事件」和 Flink 窗口的「事件」数，同一批数据应当一致。

## 参数

| 参数 | 默认 | 说明 |
|---|---|---|
| `--bootstrap` | `127.0.0.1:9092` | Kafka 地址 |
| `--topic` | `school-behavior-events` | 事件 topic |
| `--group` | `school-analytics-flink` | 消费组 |
| `--redisHost` / `--redisPort` | `127.0.0.1` / `6379` | 结果写入地址 |
| `--window` | `5` | 窗口秒数 |
