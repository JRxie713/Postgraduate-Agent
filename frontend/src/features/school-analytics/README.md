# 第 5 组：择校 · 政策 · 实时热度（前端模块）

## 目录说明

```
frontend/src/features/school-analytics/
├── api.js                     # 本模块接口封装（复用 api/http.js 的 request）
├── track.js                   # 埋点工具：VIEW/SEARCH/FAVORITE/UNFAVORITE/COMPARE/POLICY_CLICK/STAY
├── SchoolAnalyticsPage.vue    # 模块入口，含四个 Tab
└── panels/
    ├── RecommendPanel.vue     # 择校条件 + 冲稳保结果 + 院校详情（停留计时）
    ├── ComparePanel.vue       # 院校横向对比（最多 6 所）
    ├── PolicyPanel.vue        # 政策列表 + 订阅 / 取消订阅
    └── HeatPanel.vue          # 热度排行、地区热度、分钟趋势、埋点日志配置
```

本模块**不修改** `App.vue`、`HomeView.vue`、`package.json`、`vite.config.js`，
也不新增第三方依赖（趋势图用内联 SVG，排行条用 CSS 画）。

## 集成方式（由组长 / 集成人操作）

在 `HomeView.vue` 中加一行 import，并在现有 Tab 列表里加一个入口即可：

```js
// HomeView.vue <script setup>
import SchoolAnalyticsPage from '../features/school-analytics/SchoolAnalyticsPage.vue'

const tab = ref('school-analytics') // 或保留原默认，把入口放到菜单里
```

```vue
<!-- HomeView.vue 模板中，与其他面板并列 -->
<SchoolAnalyticsPage v-if="tab === 'school-analytics'" :user-id="user?.id" />
```

侧边栏 / 顶部菜单增加一项：

```vue
<button :class="{ active: tab === 'school-analytics' }" @click="tab = 'school-analytics'">
  择校与热度
</button>
```

`user?.id` 是 HomeView 里已登录用户对象，`SchoolAnalyticsPage` 的 `userId` 用于埋点上报与画像查询；
传空值时页面正常展示，只是不上报埋点。

## 依赖的后端接口

| 方法 | 路径 | 用途 |
|---|---|---|
| GET | `/api/school/options` | 院校下拉 |
| POST | `/api/school/recommend` | 冲稳保推荐 |
| POST | `/api/school/compare` | 院校对比 |
| POST | `/api/school/events` | 埋点上报 |
| GET | `/api/school/heat/ranking` | 今日热度榜 |
| GET | `/api/school/heat/regions` | 地区热度 |
| GET | `/api/school/heat/trend` | 分钟级趋势 |
| GET | `/api/school/heat/profile/{userId}` | 实时行为画像 |
| GET | `/api/school/heat/runtime` | 流计算链路状态 |
| GET / PUT | `/api/school/event-log-config` | 埋点开关 / 采样率 / 日志级别 |
| GET | `/api/policies` | 政策列表 |
| GET / POST / DELETE | `/api/policies/subscriptions` | 订阅管理 |

## 演示路径

1. 择校推荐：填专业 / 分数 / 地区 → 生成冲稳保；点「浏览详情」会记录 VIEW，关闭详情按停留时长上报 STAY；
2. 收藏 / 加入对比：分别产生 FAVORITE、COMPARE 事件；
3. 打开「热度看板」：看排行、地区、趋势，顶部「已消费事件」数字会随埋点增长（约 5 秒一批）；
4. 在「埋点日志配置」关掉 VIEW → 再回择校页浏览，热度不再增长，日志也不再输出，即验收「管理员关闭埋点后不再进入统计」。
