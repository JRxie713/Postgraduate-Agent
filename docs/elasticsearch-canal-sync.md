# Elasticsearch + Canal 数据同步部署指南

把业务库（MySQL）的可搜索数据实时同步到 Elasticsearch，用于后续全文检索。
本指南只覆盖**数据同步链路**：全量同步（后端启动时一次性灌入）+ 增量同步（Canal 消费 binlog 实时更新）。

---

## 一、整体架构

```
MySQL (业务库 kaoyan)
   │  binlog (ROW)
   ▼
Canal Server (Docker, :11111)  ──解析 binlog──►  后端 CanalConsumer
                                                   │
                                                   ▼
                              Elasticsearch (Docker, :9200)  ← 索引 kaoyan_search
```

- **全量同步**：后端启动时，`FullIndexSyncRunner` 把 4 张表一次性读出来写入 ES（按 `docType:bizId` 幂等 upsert，不删数据）。
- **增量同步**：后端 `CanalConsumer` 连接 Canal Server，订阅 `kaoyan.*` 的 binlog，增删改实时反映到 ES。
- 同步的表：`question_content`、`school_major`、`policy_notice`、`interview_question_bank`。

---

## 二、前置条件与 2026-12-19 本机实际边界

1. **binlog 已开启**：本机 MySQL `5.5.32-log`，实测 `log_bin=ON`、`binlog_format=ROW`。MySQL 5.5 不提供 `binlog_row_image`，不要把该变量的查询失败误判为 ROW 模式不可用；支持该变量的新版本应设为 `FULL`。
2. **Canal 复制账号已修复**：专用账号已授予 `SELECT, REPLICATION SLAVE, REPLICATION CLIENT`，并重启 `canal-server` 使配置生效。账号密码不写入文档；新机器应使用自己的凭据配置。
3. **表引擎未被本次验收改动**：实际 `question_content`、`school_major`、`policy_notice` 为 MyISAM，`interview_question_bank` 为 InnoDB。MyISAM 的增删改可以产生 ROW binlog，但不提供事务保证；本轮只验收真实同步链路，不把结果扩大为事务一致性证明。生产环境如需事务一致性，应另行评估并转换为 InnoDB。

如需在新机器复现，应开启 ROW binlog、创建具备上述权限的 Canal 账号，并按实际 MySQL 版本核对配置。

---

## 三、拉取镜像（你自己执行）

compose 文件在 [deploy/docker-compose.yml](../deploy/docker-compose.yml)。先拉镜像，再启动（避免 compose 自动触发拉取）。

### 1. 拉 Elasticsearch 9.2.3

直接拉官方源（实测可用）：

```powershell
docker pull docker.elastic.co/elasticsearch/elasticsearch:9.2.3
```

拉取失败（大层偶发 EOF）时多试几次，已下载的层会复用。

> ⚠️ 拉完务必校验镜像是否完整。曾出现中断拉取导致镜像里 `/usr/local/bin/docker-entrypoint.sh` 变成 **0 字节**，容器启动即退出（ExitCode=0 且无任何日志）。校验命令：
> ```powershell
> docker run --rm --entrypoint /bin/bash docker.elastic.co/elasticsearch/elasticsearch:9.2.3 -c "stat -c %s /usr/local/bin/docker-entrypoint.sh"
> ```
> 正常应为 `3510` 左右；若是 `0`，执行 `docker rmi 该镜像` 后重新拉取。

### 2. 拉 Canal Server

```powershell
docker pull canal/canal-server:v1.1.8
```

### 3. 确认镜像就绪

```powershell
docker images --format "{{.Repository}}:{{.Tag}}" | Select-String "elasticsearch|canal"
```

应能看到：
- `docker.elastic.co/elasticsearch/elasticsearch:9.2.3`
- `canal/canal-server:v1.1.8`

---

## 四、启动 ES + Canal

在 `deploy/` 目录下执行（用 `--pull never` 硬性禁止重复拉取）：

```powershell
cd d:\idea-code\Postgraduate-Agent\deploy
docker compose up -d --pull never
```

查看状态：

```powershell
docker compose ps
curl http://127.0.0.1:9200
```

ES 返回 JSON（含 `"version" : "9.2.3"`）即正常。

---

## 五、安装 IK 中文分词插件（ES 9.2.3）

ES 容器启动后，进入容器安装与 ES 版本严格匹配的 IK 插件，然后重启：

```powershell
docker exec -it es01 bin/elasticsearch-plugin install https://release.infinilabs.com/analysis-ik/stable/elasticsearch-analysis-ik-9.2.3.zip
docker restart es01
```

> IK 插件版本必须与 ES 版本完全一致（这里都是 `9.2.3`）。若该 URL 下载失败，可先把 zip 下到宿主机，再 `docker cp` 进去离线安装。

验证插件加载：

```powershell
curl http://127.0.0.1:9200/_cat/plugins?v
```

应能看到 `analysis-ik`。

> **当前降级边界**：2026-12-19 本轮实测 `_cat/plugins` 中没有 `analysis-ik`，当前业务索引使用 `standard` 分词器。Canal 同步和深分页接口可以在此模式下验收，但不能据此宣称 IK 中文分词效果已验收。装上与 ES 版本严格匹配的 IK 后，需调用一次重建接口（见下文）并重新验证中文分词与相关性排序。

---

## 六、启动后端，触发全量同步

后端配置（`application.yml` / `.env`）默认已指向：
- ES：`http://127.0.0.1:9200`（无认证）
- Canal：`127.0.0.1:11111`，订阅 `kaoyan\..*`

启动后端：

```powershell
cd d:\idea-code\Postgraduate-Agent\backend
.\mvnw.cmd spring-boot:run
```

启动日志中应出现（顺序）：
1. `[SEARCH] 索引 kaoyan_search 创建成功（IK 分词器）`
2. `[SEARCH] 表 question_content -> ES 同步 14 条`（以及 school_major/policy_notice/interview_question_bank）
3. `[SEARCH] 全量同步完成，共写入 N 条文档`
4. `[CANAL] 增量消费者已启动，目标 127.0.0.1:11111 / example`
5. `[CANAL] 已连接 canal-server ...`

验证 ES 文档数（应 = 4 张表行数之和）：

```powershell
curl http://127.0.0.1:9200/kaoyan_search/_count
```

当前数据量预期：question_content 14 + school_major 25 + policy_notice 8 + interview_question_bank 18 = **65 条**。

---

## 七、验证增量同步

1. 在 MySQL 里改一条数据：
   ```sql
   UPDATE kaoyan.policy_notice SET title = '测试增量同步' WHERE id = 1;
   ```
2. 后端日志会打印 `[CANAL] upsert ...`（debug 级别，`log4j2.xml` 调成 DEBUG 可见）。
3. 查 ES 确认已更新（PowerShell 5 下 `Invoke-WebRequest` 默认按 Latin-1 解码，中文会显示乱码，用下面方式按 UTF-8 解码）：
   ```powershell
   $r = Invoke-WebRequest -Uri "http://127.0.0.1:9200/kaoyan_search/_doc/policy:1" -UseBasicParsing
   [System.Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray())
   ```
4. 再删一条验证删除：
   ```sql
   -- 先 INSERT 一条测试数据再 DELETE，避免删真实数据
   ```
   后端日志出现 `[CANAL] delete ...`，ES 中对应文档消失。

> 实测结果：全量同步 65 条与 MySQL 行数完全一致。2026-12-19 最终独立验收使用临时 `policy_notice` 数据，真实执行 MySQL `INSERT`、`UPDATE`、`DELETE`，由 Canal Server 和后端消费者同步到 `kaoyan_search`：新增后 1052 ms 在 ES 读到对应文档且标题匹配，修改后 551 ms 读到新标题，删除后 1066 ms 确认文档消失。每一阶段均直接检查 ES 文档状态，不以消费者启动日志代替验收。验收结束后临时政策、一次性 STUDENT / ADMIN 及其用户组关系均已清理，业务索引恢复为 65 条。

### 超过 10000 条窗口的真实深分页验收（2026-12-19）

本轮使用管理员 `search:manage` 权限，在独立索引 `kaoyan_deep_demo` 中实际生成并可见 **50,000 条**文档，未污染业务索引 `kaoyan_search`。`GET /api/search/deep/stats` 返回 `exists=true`、`docCount=50000`、`maxResultWindow=10000`；ES 索引默认值也确认是 `10000`。

| 验收项 | 实际请求 | 结果 |
|---|---|---|
| 游标深分页 | `GET /api/search/deep?keyword=考研&anchor=10000&size=20` | 通过；返回连续 `seq=10001..10020`，`nextAnchor=10020`，本次 `tookMillis=263`、ES 上报 `took=241ms` |
| 传统深偏移对照 | `GET /api/search/deep/offset?from=10000&size=20` | 按预期拒绝；`data.success=false`，明确提示 `from + size ... [10000] but was [10020]` |

因此，超过默认窗口后必须携带上一页返回的 `anchor` 使用 `search_after`，不能把 `from + size` 当作无限分页。外层业务响应可能仍为 `code=200`，验收时必须继续检查 `data.success` 和具体错误，不能只看 HTTP 200。

独立索引 `kaoyan_deep_demo` 及其 50,000 条演示数据保留用于后续演示；它们不属于业务全文索引，不计入业务文档数。

---

## 八、运维接口（管理员）

后端提供两个同步运维接口（需 ADMIN 权限 + JWT）：

| 接口 | 作用 |
|------|------|
| `POST /api/admin/search/rebuild` | 清空索引并重新全量同步（装完 IK 后调一次切换分词器） |
| `GET /api/admin/search/stats` | 查看索引文档数与健康状态 |

---

## 九、常见问题

**Q: `docker pull` 一直 EOF / 超时？**
A: 大层传输中断。已在 `daemon.json` 配置 `max-concurrent-downloads: 1`（串行下载更稳）。多试几次，已下载的层会缓存。也可换镜像加速源。

**Q: Canal 连不上 MySQL？**
A: 确认：①MySQL 监听 3306 且 `host.docker.internal` 可达宿主机；②`canal` 账号密码正确；③MySQL 已开 ROW binlog。看 `docker logs canal-server`。

**Q: 后端启动报 ES 连接失败？**
A: ES 还没起来或端口不对。先 `curl http://127.0.0.1:9200` 确认。后端全量同步失败不会阻断启动，搜索功能临时不可用，ES 恢复后重启后端即可。

**Q: 想临时关掉 Canal 增量？**
A: `.env` 设 `CANAL_ENABLED=false`，只靠启动全量同步也能把现有数据灌进 ES。

**Q: 后端启动报 `LoggerFactory is not a Logback LoggerContext ...`？**
A: `canal.client` / `canal.common` 传递引入了 logback，与项目 Log4j2 冲突。已在 `pom.xml` 中对这两个依赖排除 `logback-classic` 与 `logback-core`，不要再把它们加回来。

**Q: 后端启动报 `Unable to connect to Redis ... /127.0.0.1:6380`？**
A: 项目 `.env` 里 `REDIS_PORT=6380`、`REDIS_PASSWORD=123456`。本地可用 Docker 起一个：
```powershell
docker run -d --name redis-local --restart unless-stopped -p 6380:6379 redis:7-alpine redis-server --requirepass 123456
```
Kafka 未启动时日志里的 `TimeoutException ... fetchMetadata` 属噪音，不阻断启动（`missing-topics-fatal: false`）。

**Q: ES 容器 `Up` 后立刻 `Restarting`，日志为空？**
A: 镜像损坏（entrypoint 为 0 字节），见第三节第 1 步的校验方法，删除重拉即可。

**Q: 单节点索引健康状态 yellow？**
A: 索引已固定 `number_of_shards=1, number_of_replicas=0`，单节点不应出现 yellow；若出现，检查是否被外部脚本按默认副本数建了索引。
