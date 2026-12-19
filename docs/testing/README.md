# 课程项目测试交付

组员拉取 testing 后请先阅读 [组员任务说明](组员任务说明.md)，其中包含启动步骤、分工、个人结果表及 GitHub 提交流程。

本目录保存测试计划、实际执行结果、缺陷和待执行的页面验收用例。日期：2026-12-12（北京时间）。

最新结果见 [修复回归报告](修复回归报告-2026-12-13.md)。当前自动化 CSV/HTML 已包含新增回归和外部服务探测共 83 项；核心脚本仍只运行八个核心类。

最新状态：83 项全部通过，0 失败、0 错误、0 跳过；BUG-001 判题缺陷已修复，MySQL/Redis/Kafka 探测及完整应用启动通过。此前结果见 [复测历史](复测报告-2026-12-13.md)。

## 阅读顺序

1. [测试计划](测试计划.md)：范围、环境、方法和完成标准。
2. [自动化执行结果](自动化执行结果.md) / [HTML 报告](自动化报告.html)：从实际 Surefire 结果生成。
3. [自动化执行记录 CSV](自动化执行记录.csv)：Excel 可直接打开，一行对应一个自动化场景。
4. [人工验收用例 CSV](人工验收用例.csv)：已缩减为 12 条关键流程；当前未执行。填写方式见下方。
5. [缺陷记录](缺陷记录.md) 和 [测试报告](测试报告.md)。

## 人工验收精简要求（2026-12-13 修订）

课程项目按“现有 83 项自动化结果 + 12 条人工关键流程 + 缺陷回归记录”交付。人工清单已由 38 条缩减为 12 条，原 38 条均未执行，没有删除已执行证据。当前 12 条仍为未执行。

- 范围：登录退出、错误密码、未登录访问、正确刷题、错题收录、学习计时、模考交卷、刷新续考、用户隔离、面试、聊天、择校。
- 组员只需填写 CSV 的“实际结果、状态、证据”三列。实际结果写一两句话；状态使用通过、失败、阻塞。未操作的保持未执行。失败项在缺陷记录中补复现步骤。
- 登录、刷题或错题、学习统计、模考报告各保留一张关键结果图；其他流程按需留图，正常情况下总计约 4～8 张，不要求每步截图。失败项另补错误截图或接口响应。
- 截图放在 docs/testing/evidence/，文件名带用例编号，例如 MAN-007-模考报告.png；CSV 证据列填文件名或缺陷编号。
- 3 人可按 MAN-001～003/009、MAN-004～006/011、MAN-007～008/010/012 分工；4～5 人再拆分，各自负责约 2～4 条。
- 环境和数据齐备时预计共 2～4 人小时；缺陷修复及排查另计。先准备两个学生账号、固定题目和试卷。

不再逐条人工重复选项解析、计时边界、参数校验等已有自动化场景。原精简范围不要求独立性能测试、浏览器兼容性矩阵、AI 回答质量评测，以及 Kafka/Flink/Canal/ES 专项业务链路；2026-12-19 按新增任务已补充独立页面效率测试，详见下节。真实消息全链路不能因连接检查通过而记为已验证。

交付时汇总：一份测试报告、一份 12 条人工执行表、已有自动化报告及测试代码、缺陷记录和关键截图。测试计划保留作范围说明，不要求每位组员另写一份报告。最终结论只覆盖实际执行范围。

## 页面效率测试与优化（2026-12-19）

统一入口为 `frontend/perf/audit.mjs`，使用 Lighthouse、Chrome Launcher 和 Puppeteer，对 `npm run build` 后的生产预览执行测试。支持 Chrome/Edge、桌面/移动端、单页或多页、多次运行中位数、认证注入、角色跳过和目标页断言；不以开发服务器结果代替生产结果。优化清单、实测数据和问题解决方案见 [测试报告](测试报告.md)。

### 启动与执行

先在一个 PowerShell 窗口启动生产预览：

```powershell
cd frontend
npm ci
npm run build
npm run preview -- --host 127.0.0.1 --port 4173
```

再在另一个窗口执行全项目匿名测试：

```powershell
cd frontend
npm run perf:audit -- --label=full-project-anonymous --devices=desktop,mobile --pages=all --runs=3
```

受保护页面必须使用真实测试账号。学生和管理员应分别运行，角色不匹配的页面会明确跳过：

```powershell
$env:PERF_USERNAME='真实测试账号'
$env:PERF_PASSWORD='真实密码'
npm run perf:audit -- --label=student-desktop --devices=desktop --pages=all --runs=3

# 已有令牌时也可使用 PERF_AUTH_TOKEN / PERF_REFRESH_TOKEN；不要把令牌写入文档或提交到仓库。
Remove-Item Env:PERF_USERNAME,Env:PERF_PASSWORD,Env:PERF_AUTH_TOKEN,Env:PERF_REFRESH_TOKEN -ErrorAction SilentlyContinue
```

- `--pages` 支持 `all` 或逗号列表，例如 `plan,assistant,mock`；`--url` 可覆盖测试地址，也可用 `PERF_BASE_URL`。
- 工具先校验 `/api/user/current`，再检查最终 hash 与 `.crumb strong`，防止把登录页、权限回退页或白屏误记为目标业务页。失败批次返回非零退出码。
- 无账号时只实测公开登录页，其余页面列入 `skipped`，不能写成“全页面性能通过”。模拟接口只能验证工具和交互，不能作为真实业务性能成绩。
- 原始 JSON/HTML 和汇总报告写入 `frontend/perf/results/`。该目录已 Git 忽略，组内共享时单独归档脱敏报告；账号、密码和令牌不写入汇总。

2026-12-19 后续已使用真实 Spring Boot、MySQL、Redis、Elasticsearch 及专用 STUDENT / ADMIN 测试账号补齐复测。14 个页面入口共形成 28 组桌面/移动端结果，失败 0、跳过 0；每页每端运行 3 次并取中位数。完整汇总为本机 `frontend/perf/results/real-full-project-summary.html`，账号、密码和令牌未写入报告。早期临时接口结果仅保留作交互回归说明，不计入真实性能成绩。

## 运行核心自动化

要求 JDK 17、Maven 或项目 Maven Wrapper；导出工具另需 Python 3。首次构建需下载 Maven 依赖。测试不需要启动前端或连接现有 MySQL，不读取业务账号密码。已有学习中心测试依赖仓库 docs/sql，请保留完整目录结构。

在项目根目录 PowerShell 执行：

```powershell
.\docs\testing\run-core-tests.ps1
# 依赖已缓存时：
.\docs\testing\run-core-tests.ps1 -Offline
```

脚本选择八个核心测试类；不修改 Maven 默认测试规则，也不禁用原有测试。若脚本返回失败，应查看具体失败项，不能把导出报告成功等同于测试通过。

仅用 Java/Maven 运行、不导出文档：

```powershell
cd backend
mvn "-Dtest=LearningCenterTest,LearningApiTest,JwtSessionTest,SecurityChainTest,AuthServiceTest,PracticeQuestionSupportTest,PracticeServiceTest,MockExamServiceTest" test
```

JUnit 源码位于 backend/src/test/java/com/demo/scaffoldbackend；原始执行结果位于 backend/target/surefire-reports。请勿把包含完整环境属性的原始 XML 或启动日志直接公开；本目录导出文件只保留用例名称、状态、耗时等字段。

## 全量与真实环境测试

`cd backend; mvn test` 还会执行原有 `ScaffoldBackendApplicationTests.contextLoads`，它启动完整应用，使用应用配置，要求真实依赖可连接。首轮曾因 MySQL 不可达阻塞；2026-12-13 最新复测该用例已通过。

`MySqlLearningCompatibilityTest` 默认跳过，需显式设置 `LEARNING_MYSQL_SMOKE=true` 才执行。它读取 backend/.env，包含事务回滚写入场景；必须先配置独立测试库和所需账号/记录，不能直接对日常业务库执行。核心脚本不包含该类。

页面验收需要单独启动前后端和相应服务。前端构建成功不等于页面验收通过。不要将待执行人工用例改为通过，除非有真实操作记录。
