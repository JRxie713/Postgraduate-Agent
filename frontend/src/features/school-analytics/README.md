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
    └── HeatPanel.vue          # 热度排行、地区热度、分钟趋势；管理员额外可见埋点配置
```

本模块自身不新增第三方依赖（趋势图用内联 SVG，排行条用 CSS 画），只复用现有的 `api/http.js`。
模块已挂到首页左侧菜单「智能择校」，入口在 `HomeView.vue` 中，只增加了一个 import、一个菜单按钮和一个 `<section>`，没有改动 `App.vue`、`package.json`、`vite.config.js`。

## 首页入口

```vue
<!-- HomeView.vue：与其他 Tab 并列 -->
<button :class="{ active: tab === 'schoolAnalytics' }" @click="tab = 'schoolAnalytics'">
  智能择校
</button>

<section v-else-if="tab === 'schoolAnalytics'">
  <SchoolAnalyticsPage :user-id="user ? user.id : null" :admin-mode="isAdmin" />
</section>
```

- `user?.id` 用于埋点上报与行为画像；
- `adminMode` 为 true 时，热度看板才展示「埋点日志配置」和 Kafka 链路状态，学生端不显示；
- 另有一个本地预览页 `frontend/school-analytics-preview.html`，不参与正式菜单，方便单独调试模块。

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
