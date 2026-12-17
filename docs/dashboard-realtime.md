# 两端大屏实时推送

管理员「平台管理」和学生「学习中心」使用 Kafka + SSE 更新数据，已移除 30 秒 / 15 秒统计轮询。

## 数据链路

1. 用户、院校、资讯、题库和学习等相关 REST 写操作成功后，标记统计发生变化。
2. `DashboardEvents` 每 500ms 合并待发布通知，投递至 Kafka 的 `dashboard-updates` 主题。发送失败保留待发布状态并重试。
3. 学习时长消费者在数据库统计、Redis 排行榜更新完成后，也投递更新通知。
4. 每个后端实例使用独立消费组接收广播，标记本实例的 SSE 订阅需要更新。
5. 后端只为需要更新的订阅重新计算完整快照，通过 `snapshot` 事件推送。无变更时只发连接心跳，不查询统计数据。

## 接口与权限

- `/api/realtime/admin`：仅 ADMIN，推送平台汇总。
- `/api/realtime/learning?days=7&month=2026-12`：仅 STUDENT，用户 ID 从登录身份取得，推送当前用户选定时间范围的数据。
- 使用带 Authorization 头的 fetch 流，不将令牌放入 URL。
- 每次快照和连接心跳均检查 JWT 与 Redis 登录会话。会话失效后结束推送。
- SSE 响应禁用缓存及 Nginx 缓冲；若部署在其他反向代理后，也须允许流式转发。

## 页面行为

- 建立连接即发送最新快照；断线指数退避重连，重连后重新同步完整快照。
- 页面隐藏时断开连接，重新可见时连接并同步；卸载组件时取消流和重连任务。
- 学生切换日期范围或日历月份时重建订阅；管理员可暂停实时推送。
- 保留手动刷新；旧 HTTP 响应不会覆盖较新的推送数据。
- 连接心跳每 20 秒发送；45 秒未收到流数据时客户端主动重连。
- 学习计时仍以业务心跳确认的数据为准，不把浏览器本地经过的时间当成已保存时长。
- 应用之外直接修改数据库不会自动发布事件，可手动刷新或重连获取最新数据。

## 验证

后端常规测试：

```powershell
mvn '-Dtest=DashboardEventsTest,DashboardMutationAdviceTest,DashboardStreamControllerTest,DashboardStreamSecurityTest,DashboardManagementTest,LearningCenterTest' test
```

真实本地 Kafka（127.0.0.1:9092）到两端 SSE 的集成测试：

```powershell
mvn '-Dtest=DashboardKafkaLiveTest' '-Ddashboard.live=true' test
```

该测试使用真实 Kafka 和生产监听器，业务统计服务使用测试数据，通过 HTTP SSE 响应验证两端快照更新及内容隔离，不修改业务数据库。

前端：

```powershell
node --test tests/dashboardStream.test.js
npm run build
```

后端重启后自动声明 Kafka 主题。需保持 Kafka、Redis、MySQL 可用。
