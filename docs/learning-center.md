# 学习中心

学生侧「学习打卡」「数据大屏」已合并为「学习中心」。管理员保留平台数据大屏，学习时长与学生使用同一份明细。智能择校页面及其接口保持原样。

## 启动

按项目原有方式启动 MySQL、Redis、Kafka 和后端、前端。**更新后需重启后端**。

后端默认从 `backend/src/main/resources/db/learning-center.sql` 自动创建六张新表，全部使用 `CREATE TABLE IF NOT EXISTS`，不清空或修改旧业务表。
若部署账户没有建表权限，先用有权限的账户执行 `docs/sql/modules/06-learning-center.sql`，再设置 `learning.schema-initialize=false`。
两个脚本的表结构一致，文档脚本额外选择 `kaoyan` 数据库。

Kafka 自动创建独立主题 `learning-time-events`，消费组 `learning-center-v1`，与择校主题及消费工厂隔离。

## 操作与统计规则

- 日常练习：打开题目或开始每日训练后自动计时；浏览题库列表、历史记录和训练成绩页不计时。自动使用当前题目科目。
- 复试训练：进入进行中的面试作答后自动计时。结束、放弃面试时后端结算；原有面试截止时间独立运行。
- 练习和复试离开作答界面、切至后台时自动暂停，返回前台作答后自动继续。页面关闭使用 keepalive 尽力保存最后一个片段；异常退出最多丢失最后一个未确认心跳区间。
- 练习和复试每 20 秒心跳，超过 75 秒未同步只保留已确认片段。浏览器检测到断网时暂停，恢复时丢弃未确认区间；无法被浏览器检测的短暂网络延迟按心跳容忍窗口处理。
- 独立模考不显示额外计时条。仅累计作答页面处于前台时消耗的考试时间，保存退出、离开页面、切后台和断网时暂停学习累计，返回作答自动继续。考试本身的截止时间保持原规则，后台消耗不计入学习中心。
- 模考与练习、复试共用心跳结算机制，不再由后台任务或学习中心查询按考试开始时间补齐时长。交卷前结算，不计批改等待时间；异常关闭时丢弃未确认的尾段。
- 同一账号共用数据库用户行锁，三个来源同时只允许一个前台计时会话。单个前台页面有独立 owner token，旧页面不能操作新页面接管的会话。
- 旧版 exam-countdown 会话在首次读取/操作时自动终止，不再增长。已经写入的历史时长保留，无法根据旧数据准确推断退出时间，因此不自动扣减。
- 服务端按秒记录；按北京时间跨零点拆分，累计后再显示分钟。心跳请求不接受客户端自报时长。
- 达到每日目标即自动打卡，默认 60 分钟，可调整为 1～720 分钟。日历和连续天数按当前目标重新计算，今天未达标时可显示截至昨天的连续天数。
- 旧版手填记录与新版计时隔离，不回填为系统有效时长；旧手填提交接口返回 410。
- 学习中心展示已确认时长，计时器的本地数字仅是估计；后台标签页降低中心刷新频率。计时不等于专注证明。

## 数据链路

1. `study_profile` 用户行锁串行化计时操作；`study_session` 保存计时状态。
2. 每次结算，在一个 MySQL 事务内写 `study_segment` 和 `study_outbox`。
3. 定时投递器每 5 秒将事件 ID 发往 Kafka，以用户 ID 为分区键；发送失败保留待发送记录。已发送但未被确认消费的事件每 60 秒重试。
4. 消费者按事实明细重算 `study_daily`，登记 `study_consumed_event`。重复或乱序事件不会增量重复累计。数据库或 Redis 异常会触发持续重试。
5. Redis `learning:active:{userId}` 保存短期活跃镜像；`learning:rank:{date}` 保存日时长榜，保留 32 天。Redis 计分只允许绝对累计值向上更新。
6. 概览直接读 MySQL 已确认明细，不依赖 Kafka 及时消费；榜单在事件同步且缓存完整时读 Redis，否则回退数据库。Redis 清空不会丢学习记录。

`study_daily` 是可重建的异步投影，不是唯一账本。`study_segment` 才是时长来源；学习明细、outbox 和已消费 ID 目前不自动清理，后续可按业务保留周期归档。

## 接口

所有 `/api/learning/**` 接口要求学生登录，只使用认证主体的用户 ID。

| 接口 | 用途 |
| --- | --- |
| `GET /api/learning/summary?days=7` | 统一概览，支持 7 / 30 天 |
| `GET /api/learning/sessions/current` | 当前运行中或暂停的会话 |
| `POST /api/learning/sessions` | 开始或恢复，参数 source、subject、businessId、ownerToken |
| `POST /api/learning/sessions/action` | heartbeat / pause / end / suspend（丢弃未确认尾段），参数 sessionId、ownerToken、action |
| `PUT /api/learning/goal` | 设置每日目标，参数 minutes |

## 验证

```powershell
cd backend
mvn -o -Dtest=LearningCenterTest test
cd ../frontend
npm run build
npx eslint src/features/learning src/features/mock-exam/components/ExamTaking.vue src/features/practice/PracticeView.vue src/views/HomeView.vue src/views/InterviewPanel.vue src/api/http.js
```

自动化测试用 H2 的 MySQL 模式执行真实增量表结构，覆盖跨天、暂停恢复、心跳超时、并发互斥、用户隔离、考试截止、事务回滚和事件重放。Redis、Kafka 用替身隔离，不依赖本机外部服务。

可选真实 MySQL 兼容性检查（在 backend 目录运行，读取本机 `.env`，不会输出密码或令牌）：

```powershell
$env:LEARNING_MYSQL_SMOKE='true'
mvn -o '-Dtest=LearningCenterTest,MySqlLearningCompatibilityTest' test
```

该检查验证 MySQL `DATETIME` 返回的 `LocalDateTime`，并通过 MVC 测试入口调用本机 test1 账号已有面试、模考的开始计时接口；所有测试写入在事务中回滚。账号或业务记录不存在时跳过对应检查。修复计时服务后需重启正在运行的后端进程。

人工验收：三个入口分别计时并退出，检查中心来源分布和总时长；刷新、开两个标签页、临时断网后恢复，确认不重复累计；停止 Kafka 后继续学习，明细应仍可读，Kafka 恢复后 pendingEvents 自动归零。
