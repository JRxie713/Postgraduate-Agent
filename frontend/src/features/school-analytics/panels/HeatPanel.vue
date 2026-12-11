<template>
  <div class="sa-heat">
    <div class="sa-card">
      <div class="sa-card-head">
        <div>
          <h3>实时热度看板</h3>
          <p class="sa-hint">
            {{ adminMode
              ? '数据链路：前端埋点 → 结构化日志 → Kafka(school-behavior-events) → 5 秒窗口流式计算 → Redis / MySQL。'
              : '按浏览、收藏、对比、停留等行为实时聚合，每 5 秒刷新一批；下拉可选择院校查看分钟趋势。' }}
          </p>
        </div>
        <div class="sa-head-actions">
          <!-- 入口放在「数据从哪来」旁边，而不是新开菜单，避免成为孤立的运维页 -->
          <button class="sa-btn sa-btn-ghost" @click="$emit('pipeline')">运行链路</button>
          <button class="sa-btn" @click="refresh">刷新</button>
        </div>
      </div>

      <div v-if="adminMode" class="sa-runtime">
        <span>Topic：<b>{{ runtime.topic || 'school-behavior-events' }}</b></span>
        <span>消费组：<b>{{ runtime.consumerGroup || 'school-analytics-stream' }}</b></span>
        <span>已消费事件：<b>{{ runtime.consumedTotal ?? 0 }}</b></span>
        <span class="sa-pulse">5s 微批聚合</span>
        <button class="sa-link" @click="$emit('pipeline')">Flink 旁路与实时日志 →</button>
      </div>

      <div class="sa-heat-grid">
        <div>
          <h4 class="sa-sub-title">热门院校 Top {{ ranking.length }}</h4>
          <ul class="sa-rank">
            <li v-for="item in ranking" :key="item.school"
                :class="['sa-rank-item', { active: selectedSchool === item.school }]"
                @click="selectSchool(item.school)">
              <span class="sa-rank-no">{{ item.rank }}</span>
              <div class="sa-rank-main">
                <div class="sa-rank-top">
                  <strong>{{ item.school }}</strong>
                  <em>{{ item.score }} 分</em>
                </div>
                <div class="sa-bar"><i :style="{ width: barWidth(item.score) }"></i></div>
                <div class="sa-rank-meta">浏览 {{ item.viewCount }} · 收藏 {{ item.favoriteCount }} · 对比 {{ item.compareCount }}</div>
              </div>
            </li>
            <li v-if="!ranking.length" class="sa-empty">暂无热度数据，先在择校页浏览/收藏几所院校</li>
          </ul>
        </div>

        <div>
          <h4 class="sa-sub-title">浏览 / 收藏 / 对比趋势（最近 {{ minutes }} 分钟）</h4>
          <div v-if="trend" class="sa-trend">
            <div class="sa-trend-head">
              <strong>{{ trend.school }}</strong>
              <span :class="['sa-direction', trend.direction]">{{ directionLabel(trend.direction) }}</span>
              <em>累计 {{ trend.totalScore }} 分</em>
            </div>
            <svg class="sa-spark" viewBox="0 0 300 80" preserveAspectRatio="none">
              <polyline :points="sparkPoints" fill="none" stroke="#2563eb" stroke-width="2"></polyline>
              <polyline :points="sparkArea" fill="rgba(37,99,235,0.12)" stroke="none"></polyline>
            </svg>
            <div class="sa-axis">
              <span>{{ trend.points[0]?.minute }}</span>
              <span>{{ trend.points[trend.points.length - 1]?.minute }}</span>
            </div>
            <div class="sa-trend-sum">
              <span>峰值热度 {{ maxScore }}</span>
              <span>收藏 {{ sumOf('favoriteCount') }}</span>
              <span>对比 {{ sumOf('compareCount') }}</span>
            </div>
          </div>
          <p v-else class="sa-empty">选择左侧任一院校查看分钟级趋势</p>

          <h4 class="sa-sub-title sa-gap-top">地区热度</h4>
          <div class="sa-regions">
            <div v-for="item in regions" :key="item.school" class="sa-region">
              <span>{{ item.school }}</span>
              <div class="sa-bar"><i :style="{ width: regionWidth(item.score) }"></i></div>
              <em>{{ item.score }}</em>
            </div>
            <p v-if="!regions.length" class="sa-empty">暂无地区热度，埋点事件会带上 region 字段</p>
          </div>
        </div>
      </div>
    </div>

    <div v-if="adminMode" class="sa-card">
      <div class="sa-card-head">
        <div>
          <h3>埋点日志配置（管理员）</h3>
          <p class="sa-hint">关闭某类埋点后，事件不写日志、不进 Kafka、不参与统计；日志级别通过 log4j2 运行时热更新，无需重启。</p>
        </div>
        <span class="sa-stamp">{{ configMessage }}</span>
      </div>

      <table class="sa-config-table">
        <thead>
        <tr>
          <th>事件类型</th>
          <th>说明</th>
          <th>启用</th>
          <th>采样率</th>
          <th>日志级别</th>
          <th>操作</th>
        </tr>
        </thead>
        <tbody>
        <tr v-for="row in configs" :key="row.eventType">
          <td><code>{{ row.eventType }}</code></td>
          <td class="sa-desc">{{ row.description }}</td>
          <td><input v-model="row.enabled" type="checkbox" /></td>
          <td>
            <input v-model.number="row.sampleRate" type="number" min="0" max="1" step="0.1" class="sa-rate" />
          </td>
          <td>
            <select v-model="row.logLevel">
              <option v-for="level in levels" :key="level" :value="level">{{ level }}</option>
            </select>
          </td>
          <td><button class="sa-btn" @click="save(row)">保存</button></td>
        </tr>
        <tr v-if="!configs.length">
          <td colspan="6" class="sa-empty">暂无配置，请先执行 05-school-analytics.sql 初始化 event_log_config</td>
        </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import {
  eventLogConfig,
  heatRanking,
  heatRegions,
  heatRuntime,
  heatTrend,
  updateEventLogConfig
} from '../api'

const props = defineProps({
  // 埋点开关、Kafka 链路状态属于运维配置，只给管理员看；普通学生页面不展示
  adminMode: { type: Boolean, default: false }
})

const emit = defineEmits(['pipeline'])
void emit

const ranking = ref([])
const regions = ref([])
const runtime = ref({})
const trend = ref(null)
const selectedSchool = ref('')
const minutes = ref(60)
const configs = ref([])
const configMessage = ref('')
const levels = ['TRACE', 'DEBUG', 'INFO', 'WARN', 'ERROR', 'OFF']

onMounted(async () => {
  await refresh()
  if (props.adminMode) {
    await loadConfigs()
  }
})

async function refresh() {
  const [rankRes, regionRes, runtimeRes] = await Promise.all([
    heatRanking(10),
    heatRegions(8),
    heatRuntime()
  ])
  if (rankRes.code === 200) {
    ranking.value = rankRes.data || []
    if (!selectedSchool.value && ranking.value.length) {
      selectedSchool.value = ranking.value[0].school
    }
  }
  if (regionRes.code === 200) {
    regions.value = regionRes.data || []
  }
  if (runtimeRes.code === 200) {
    runtime.value = runtimeRes.data || {}
  }
  if (selectedSchool.value) {
    await loadTrend(selectedSchool.value)
  }
}

async function selectSchool(school) {
  selectedSchool.value = school
  await loadTrend(school)
}

async function loadTrend(school) {
  const res = await heatTrend(school, minutes.value)
  if (res.code === 200) {
    trend.value = res.data
  }
}

const maxScore = computed(() => {
  if (!trend.value?.points?.length) {
    return 0
  }
  return Math.max(...trend.value.points.map((item) => Number(item.score) || 0))
})

const sparkPoints = computed(() => buildPoints(false))
const sparkArea = computed(() => buildPoints(true))

function buildPoints(area) {
  const points = trend.value?.points || []
  if (!points.length) {
    return ''
  }
  const peak = Math.max(1, maxScore.value)
  const step = 300 / Math.max(1, points.length - 1)
  const coords = points.map((item, index) => {
    const x = (index * step).toFixed(1)
    const y = (80 - (Math.min(Number(item.score) || 0, peak) / peak) * 70 - 5).toFixed(1)
    return `${x},${y}`
  })
  if (area) {
    return `0,80 ${coords.join(' ')} 300,80`
  }
  return coords.join(' ')
}

function sumOf(field) {
  return (trend.value?.points || []).reduce((total, item) => total + Number(item[field] || 0), 0)
}

function barWidth(score) {
  const max = ranking.value.length ? Math.max(...ranking.value.map((item) => item.score)) : 1
  return `${Math.max(4, Math.round((Number(score) / Math.max(1, max)) * 100))}%`
}

function regionWidth(score) {
  const max = regions.value.length ? Math.max(...regions.value.map((item) => item.score)) : 1
  return `${Math.max(4, Math.round((Number(score) / Math.max(1, max)) * 100))}%`
}

function directionLabel(direction) {
  return { UP: '热度上升 ↑', DOWN: '热度回落 ↓', FLAT: '热度平稳 →' }[direction] || '—'
}

async function loadConfigs() {
  const res = await eventLogConfig()
  if (res.code === 200) {
    configs.value = res.data || []
  }
}

async function save(row) {
  const res = await updateEventLogConfig({
    eventType: row.eventType,
    enabled: row.enabled,
    sampleRate: row.sampleRate,
    logLevel: row.logLevel,
    description: row.description,
    updateBy: 'admin'
  })
  configMessage.value = res.code === 200
    ? `${row.eventType} 已生效：${row.enabled ? '启用' : '关闭'} / 采样 ${row.sampleRate} / ${row.logLevel}`
    : (res.message || '保存失败')
}
</script>

<style scoped>
.sa-heat {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.sa-card {
  background: #fff;
  border: 1px solid #e6e8eb;
  border-radius: 12px;
  padding: 18px 20px;
}
.sa-card-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 12px;
}
.sa-card-head h3 {
  margin: 0 0 4px;
  font-size: 16px;
  color: #1f2329;
}
.sa-hint {
  margin: 0;
  font-size: 12px;
  color: #8a9099;
  line-height: 1.6;
}
.sa-stamp {
  font-size: 12px;
  color: #067647;
}
.sa-head-actions {
  display: flex;
  gap: 8px;
  flex: none;
}
/* 次要按钮：不抢「刷新」的视觉权重 */
.sa-btn-ghost {
  background: #fff;
  border-color: transparent;
  color: var(--color-primary);
}
.sa-btn-ghost:hover {
  background: var(--color-primary-soft);
}
.sa-link {
  margin-left: auto;
  padding: 0;
  border: 0;
  background: none;
  color: var(--color-primary);
  font-size: 11px;
  cursor: pointer;
}
.sa-link:hover {
  text-decoration: underline;
}
.sa-btn {
  height: 30px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid #dcdfe3;
  background: #f7f8fa;
  font-size: 12px;
  cursor: pointer;
}
.sa-runtime {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  background: #f7f9fc;
  border: 1px dashed #d7dbe0;
  border-radius: 8px;
  padding: 8px 12px;
  font-size: 11px;
  color: #5a616b;
}
.sa-runtime b {
  color: #1f2329;
}
.sa-pulse {
  color: #067647;
}
.sa-heat-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(0, 1fr);
  gap: 20px;
  margin-top: 14px;
}
.sa-sub-title {
  margin: 0 0 10px;
  font-size: 13px;
  color: #344054;
}
.sa-gap-top {
  margin-top: 18px;
}
.sa-rank {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.sa-rank-item {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  border: 1px solid transparent;
}
.sa-rank-item:hover {
  background: #fafbfc;
}
.sa-rank-item.active {
  border-color: #b9cdff;
  background: #f5f8ff;
}
.sa-rank-no {
  width: 20px;
  font-size: 12px;
  color: #8a9099;
  text-align: center;
}
.sa-rank-main {
  flex: 1;
}
.sa-rank-top {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: #1f2329;
}
.sa-rank-top em {
  font-style: normal;
  color: #b45309;
}
.sa-bar {
  height: 6px;
  border-radius: 999px;
  background: #eceff3;
  margin-top: 5px;
  overflow: hidden;
}
.sa-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #2563eb, #7c9ef5);
}
.sa-rank-meta {
  margin-top: 4px;
  font-size: 11px;
  color: #8a9099;
}
.sa-trend-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  font-size: 12px;
  color: #1f2329;
}
.sa-trend-head em {
  font-style: normal;
  color: #b45309;
}
.sa-direction {
  font-size: 11px;
  padding: 1px 8px;
  border-radius: 999px;
  background: #f4f4f5;
  color: #6b7280;
}
.sa-direction.UP {
  background: #edf7ed;
  color: #067647;
}
.sa-direction.DOWN {
  background: #fff1f0;
  color: #b42318;
}
.sa-spark {
  width: 100%;
  height: 92px;
  margin-top: 8px;
  background: #fbfcfd;
  border: 1px solid #eef0f3;
  border-radius: 8px;
}
.sa-axis {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: #8a9099;
  margin-top: 4px;
}
.sa-trend-sum {
  display: flex;
  gap: 14px;
  font-size: 11px;
  color: #5a616b;
  margin-top: 6px;
}
.sa-regions {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.sa-region {
  display: grid;
  grid-template-columns: 60px 1fr 40px;
  gap: 8px;
  align-items: center;
  font-size: 11px;
  color: #5a616b;
}
.sa-region em {
  font-style: normal;
  text-align: right;
  color: #b45309;
}
.sa-config-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}
.sa-config-table th {
  text-align: left;
  font-weight: 600;
  color: #5a616b;
  border-bottom: 1px solid #eef0f3;
  padding: 8px 6px;
}
.sa-config-table td {
  border-bottom: 1px solid #f4f5f7;
  padding: 8px 6px;
  color: #1f2329;
}
.sa-config-table code {
  background: #f4f6f8;
  border-radius: 4px;
  padding: 2px 6px;
  font-size: 11px;
}
.sa-desc {
  color: #8a9099;
  max-width: 260px;
}
.sa-rate {
  width: 70px;
  height: 28px;
  border: 1px solid #dcdfe3;
  border-radius: 6px;
  padding: 0 6px;
}
.sa-config-table select {
  height: 28px;
  border: 1px solid #dcdfe3;
  border-radius: 6px;
  font-size: 12px;
  background: #fff;
}
.sa-empty {
  font-size: 12px;
  color: #8a9099;
}
</style>
