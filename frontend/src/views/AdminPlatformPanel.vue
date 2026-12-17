<script setup>
import { computed, defineAsyncComponent, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { request } from '../api/http'
import { subscribeDashboard, streamStatusText } from '../api/dashboardStream'

const EChart = defineAsyncComponent(() => import('../components/EChart.vue'))

const data = ref(null)
const loading = ref(false)
const error = ref('')
const updatedAt = ref('')
const automatic = ref(true)
const root = ref(null)
const fullscreen = ref(false)
const streamStatus = ref('connecting')
let stopStream
let disposed = false
let revision = 0
const number = value => new Intl.NumberFormat('zh-CN').format(Number(value) || 0)
const management = computed(() => data.value?.management || {})
const resources = computed(() => management.value.resources || {})
const metrics = computed(() => [
  {
    title: '用户总数',
    value: data.value?.overview.totalUsers,
    unit: '人',
    note: '平台全部注册账号',
    icon: '用户'
  },
  {
    title: '新增用户',
    value: management.value.todayNewUsers,
    unit: '人',
    note: '今日创建的账号',
    icon: '新增'
  },
  {
    title: '今日登录用户',
    value: data.value?.overview.todayActive,
    unit: '人',
    note: '当天登录账号去重统计',
    icon: '登录'
  }
])
const palette = ['#6554df', '#4399d5', '#35ac99', '#efb15a', '#929bb0']
const axis = {
  axisLine: { show: false },
  axisTick: { show: false },
  axisLabel: { color: '#8991a5', fontSize: 11 }
}
const grid = { left: 16, right: 24, top: 24, bottom: 12, containLabel: true }
const valueAxis = {
  ...axis,
  type: 'value',
  minInterval: 1,
  splitLine: { lineStyle: { color: '#f0f1f7', type: 'dashed' } }
}
const loginOption = computed(() => ({
  color: palette,
  tooltip: { trigger: 'axis', renderMode: 'richText' },
  grid,
  xAxis: {
    ...axis,
    type: 'category',
    boundaryGap: false,
    data: (data.value?.trend || []).map(p => p.date)
  },
  yAxis: valueAxis,
  series: [
    {
      name: '登录人数',
      type: 'line',
      data: (data.value?.trend || []).map(p => p.active),
      symbolSize: 7,
      lineStyle: { width: 3 },
      areaStyle: { color: '#eeebff', opacity: 0.8 }
    }
  ]
}))
const registrationOption = computed(() => ({
  color: palette,
  tooltip: { trigger: 'axis', renderMode: 'richText' },
  grid,
  xAxis: {
    ...axis,
    type: 'category',
    data: (management.value.registrations || []).map(p => p.date.slice(5)),
    axisLabel: { color: '#8991a5', interval: 5 }
  },
  yAxis: valueAxis,
  series: [
    {
      name: '新增用户',
      type: 'bar',
      barMaxWidth: 16,
      itemStyle: { borderRadius: [4, 4, 0, 0] },
      data: (management.value.registrations || []).map(p => p.count)
    }
  ]
}))
const roleNames = { STUDENT: '学生', TEACHER: '教师', ADMIN: '管理员', UNKNOWN: '未设置角色' }
const roleOption = computed(() => ({
  color: palette,
  tooltip: { trigger: 'item', renderMode: 'richText' },
  legend: { bottom: 0, icon: 'circle', textStyle: { color: '#71798c' } },
  series: [
    {
      name: '用户角色',
      type: 'pie',
      radius: ['48%', '70%'],
      center: ['50%', '43%'],
      label: { show: false },
      emphasis: { label: { show: true, formatter: '{b}\n{c} 人', fontSize: 14 } },
      itemStyle: { borderColor: '#fff', borderWidth: 4, borderRadius: 5 },
      data: (management.value.roles || []).map(p => ({
        name: roleNames[p.name] || p.name,
        value: p.value
      }))
    }
  ]
}))
const schoolOption = computed(() => ({
  color: palette,
  tooltip: { trigger: 'axis', renderMode: 'richText', axisPointer: { type: 'shadow' } },
  grid: { left: 8, right: 35, top: 10, bottom: 8, containLabel: true },
  xAxis: { ...valueAxis, show: false },
  yAxis: {
    ...axis,
    type: 'category',
    inverse: true,
    data: (data.value?.schools || []).map(p => p.name),
    axisLabel: { color: '#596176', width: 140, overflow: 'truncate', fontSize: 12 }
  },
  series: [
    {
      name: '院校热度',
      type: 'bar',
      barMaxWidth: 14,
      showBackground: true,
      backgroundStyle: { color: '#f5f4fb', borderRadius: 5 },
      itemStyle: { borderRadius: 5 },
      label: { show: true, position: 'right', color: '#6554df' },
      data: (data.value?.schools || []).map(p => p.heat)
    }
  ]
}))
const resourceItems = computed(() => [
  { name: '院校', value: resources.value.schools, unit: '所', note: '按院校名称去重' },
  { name: '院校专业', value: resources.value.majors, unit: '条', note: '院校专业记录' },
  { name: '题库题目', value: resources.value.questions, unit: '道', note: '原始题目内容' },
  { name: '政策资讯', value: resources.value.policies, unit: '篇', note: '已入库资讯' }
])
const activities = computed(() =>
  (data.value?.activities || []).slice(0, 6).map(text => {
    const separator = text.indexOf(' · ')
    return separator < 0
      ? { time: '', text }
      : { time: text.slice(0, separator).replace('T', ' '), text: text.slice(separator + 3) }
  })
)
async function refresh() {
  if (loading.value || disposed) return
  loading.value = true
  const requestedRevision = revision
  try {
    const result = await request('/dashboard/summary')
    if (disposed || requestedRevision !== revision) return
    if (result.code !== 200 || !result.data?.management)
      throw new Error(result.message || '统计接口暂不可用')
    data.value = result.data
    updatedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
    error.value = ''
  } catch (cause) {
    if (!disposed && requestedRevision === revision)
      error.value = cause.message || '加载失败，请稍后重试'
  } finally {
    if (!disposed) loading.value = false
  }
}
function syncFullscreen() {
  fullscreen.value = document.fullscreenElement === root.value
}
function connectStream() {
  stopStream?.()
  if (!automatic.value) {
    streamStatus.value = 'disabled'
    return
  }
  stopStream = subscribeDashboard({
    url: '/api/realtime/admin',
    onSnapshot(snapshot) {
      if (disposed) return
      revision++
      data.value = snapshot
      updatedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
      error.value = ''
    },
    onStatus(status) {
      streamStatus.value = status
    }
  })
}
watch(automatic, connectStream)
async function toggleFullscreen() {
  try {
    if (fullscreen.value) await document.exitFullscreen()
    else await root.value.requestFullscreen()
  } catch {
    error.value = '当前浏览器无法进入全屏，请使用浏览器全屏功能'
  }
}
onMounted(() => {
  connectStream()
  document.addEventListener('fullscreenchange', syncFullscreen)
})
onBeforeUnmount(() => {
  disposed = true
  stopStream?.()
  document.removeEventListener('fullscreenchange', syncFullscreen)
})
</script>

<template>
  <section ref="root" class="platform-panel">
    <header class="platform-header">
      <div>
        <div class="eyebrow"><span></span> ADMINISTRATION</div>
        <h2>平台管理</h2>
        <p>用户规模、内容资源与平台使用概况</p>
      </div>
      <div class="header-actions">
        <span class="updated">{{ updatedAt ? `更新于 ${updatedAt}` : '等待首次更新' }}</span>
        <span class="updated" role="status">{{ streamStatusText[streamStatus] }}</span>
        <label class="auto-refresh"><input v-model="automatic" type="checkbox" />实时推送</label>
        <button :disabled="loading" class="primary" @click="refresh">
          {{ loading ? '刷新中…' : '刷新数据' }}
        </button>
        <button v-if="fullscreen || root?.requestFullscreen" @click="toggleFullscreen">
          {{ fullscreen ? '退出全屏' : '全屏查看' }}
        </button>
      </div>
    </header>
    <div v-if="error" class="error-banner" role="alert">
      {{ error }}{{ data ? '，当前保留上次成功更新的数据。' : '，请点击刷新数据重试。' }}
    </div>
    <div v-if="!data" class="loading-state" role="status">
      {{ loading ? '正在加载平台统计…' : streamStatusText[streamStatus] }}
    </div>
    <template v-else>
      <div class="metric-grid">
        <article v-for="(metric, index) in metrics" :key="metric.title" class="metric-card">
          <div class="metric-heading">
            <span>{{ metric.title }}</span><span class="metric-icon" :class="`tone-${index}`">{{
              metric.icon
            }}</span>
          </div>
          <div class="metric-value">
            {{ number(metric.value) }}<small>{{ metric.unit }}</small>
          </div>
          <p>{{ metric.note }}</p>
        </article>
      </div>
      <div class="chart-grid">
        <article class="panel">
          <div class="panel-heading">
            <div>
              <h3>近 7 日登录趋势</h3>
              <p>每日登录账号去重统计，含今日</p>
            </div>
            <span class="badge">用户访问</span>
          </div>
          <EChart :option="loginOption" label="近七日每日去重登录人数折线图" />
        </article>
        <article class="panel">
          <div class="panel-heading">
            <div>
              <h3>用户角色分布</h3>
              <p>平台全部账号的角色构成</p>
            </div>
            <span class="badge">账号结构</span>
          </div>
          <EChart
            v-if="management.roles?.length"
            :option="roleOption"
            label="学生、教师和管理员账号数量环形图"
          />
          <div v-else class="empty">暂无用户数据</div>
        </article>
        <article class="panel">
          <div class="panel-heading">
            <div>
              <h3>近 30 日新增用户</h3>
              <p>按账号创建日期统计，含今日</p>
            </div>
            <span class="badge">用户增长</span>
          </div>
          <EChart :option="registrationOption" label="近三十日每日新增用户柱状图" />
        </article>
        <article class="panel">
          <div class="panel-heading">
            <div>
              <h3>热门院校 TOP 5</h3>
              <p>按系统记录的院校热度排序</p>
            </div>
            <span class="badge">关注排行</span>
          </div>
          <EChart
            v-if="data.schools?.length"
            :option="schoolOption"
            label="热门院校前五名及热度横向条形图"
          />
          <div v-else class="empty">暂无院校热度数据</div>
        </article>
        <article class="panel">
          <div class="panel-heading">
            <div>
              <h3>内容资源概况</h3>
              <p>当前已入库的基础内容</p>
            </div>
            <span class="badge">资源储备</span>
          </div>
          <div class="resource-grid">
            <div v-for="item in resourceItems" :key="item.name" class="resource">
              <span>{{ item.name }}</span><strong
                >{{ number(item.value) }}<small>{{ item.unit }}</small></strong
              >
              <p>{{ item.note }}</p>
            </div>
          </div>
        </article>
        <article class="panel">
          <div class="panel-heading">
            <div>
              <h3>最近业务动态</h3>
              <p>最近记录的登录及业务事件</p>
            </div>
            <span class="badge">最近 {{ activities.length }} 条</span>
          </div>
          <ul v-if="activities.length" class="activity-list">
            <li v-for="(item, index) in activities" :key="index">
              <span class="activity-dot"></span>
              <div>
                <p>{{ item.text }}</p>
                <time>{{ item.time }}</time>
              </div>
            </li>
          </ul>
          <div v-else class="empty">暂无业务动态</div>
        </article>
      </div>
    </template>
  </section>
</template>

<style scoped>
.platform-panel {
  color: #20273a;
  min-width: 0;
}
.platform-panel:fullscreen {
  background: #f6f7fb;
  padding: 20px;
  overflow: auto;
}
.platform-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}
.eyebrow {
  font-size: 10px;
  letter-spacing: 2px;
  color: #85839c;
  display: flex;
  align-items: center;
  gap: 7px;
}
.eyebrow span {
  width: 6px;
  height: 6px;
  background: #6554df;
  border-radius: 50%;
}
.platform-header h2 {
  font-size: 22px;
  margin: 5px 0 3px;
  letter-spacing: 1px;
}
.platform-header p,
.panel-heading p {
  color: #8a90a2;
  font-size: 12px;
  margin: 0;
  line-height: 1.7;
}
.header-actions {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
}
.updated,
.auto-refresh {
  font-size: 12px;
  color: #82899a;
}
.auto-refresh {
  display: flex;
  align-items: center;
  gap: 5px;
  cursor: pointer;
}
.auto-refresh input {
  accent-color: #6554df;
}
button {
  border: 1px solid #e4e5ee;
  background: white;
  border-radius: 8px;
  padding: 7px 12px;
  color: #626a7c;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
button.primary {
  background: #6554df;
  color: white;
  border-color: #6554df;
}
button:disabled {
  opacity: 0.6;
  cursor: wait;
}
button:focus-visible,
input:focus-visible {
  outline: 2px solid #6554df;
  outline-offset: 3px;
}
.metric-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}
.metric-card,
.panel {
  background: white;
  border: 1px solid #e9eaf2;
  border-radius: 10px;
  box-shadow: 0 3px 14px #24244703;
}
.metric-card {
  padding: 10px 16px;
}
.metric-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  color: #6d7487;
}
.metric-icon {
  background: #f0edff;
  color: #7865dd;
  border-radius: 7px;
  padding: 5px 7px;
  font-size: 11px;
}
.tone-1 {
  background: #eaf6f4;
  color: #369d8b;
}
.tone-2 {
  background: #edf4ff;
  color: #4a8ac9;
}
.metric-value {
  font-size: 28px;
  line-height: 1.2;
  font-weight: 700;
  margin: 3px 0;
  font-variant-numeric: tabular-nums;
}
.metric-value small,
.resource small {
  font-size: 12px;
  font-weight: 400;
  margin-left: 7px;
  color: #9196a5;
}
.metric-card p {
  color: #9a9faf;
  font-size: 11px;
  margin: 0;
}
.chart-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr);
  gap: 12px;
}
.panel {
  padding: 14px 16px;
  min-width: 0;
}
.panel :deep(.echart) {
  height: 200px;
}
.panel-heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 6px;
}
.panel-heading h3 {
  margin: 0 0 3px;
  font-size: 15px;
  font-weight: 650;
}
.badge {
  font-size: 10px;
  padding: 5px 8px;
  border-radius: 5px;
  color: #8b82ad;
  background: #f6f4fc;
  white-space: nowrap;
}
.resource-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.resource {
  background: #f8f9fc;
  border-radius: 9px;
  padding: 10px 12px;
}
.resource > span {
  font-size: 12px;
  color: #737c90;
}
.resource strong {
  display: block;
  font-size: 22px;
  margin: 4px 0;
  font-variant-numeric: tabular-nums;
}
.resource p {
  font-size: 11px;
  color: #9ba1b1;
  margin: 0;
}
.activity-list {
  list-style: none;
  padding: 0;
  margin: 0;
  max-height: 192px;
  overflow: auto;
}
.activity-list li {
  display: flex;
  gap: 10px;
  padding: 6px 0;
  border-bottom: 1px solid #f2f3f8;
}
.activity-list li:last-child {
  border: 0;
}
.activity-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #9b8ee7;
  flex-shrink: 0;
  margin-top: 7px;
}
.activity-list p {
  font-size: 12px;
  color: #626c80;
  line-height: 1.6;
  margin: 0;
  overflow-wrap: anywhere;
}
.activity-list time {
  font-size: 10px;
  color: #a1a7b7;
  display: block;
  margin-top: 3px;
}
.empty,
.loading-state {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 200px;
  color: #9a9fb0;
  font-size: 13px;
}
.error-banner {
  background: #fff3ed;
  color: #b86f45;
  border: 1px solid #f3dbc8;
  padding: 12px 16px;
  border-radius: 8px;
  font-size: 12px;
  margin-bottom: 16px;
}
@media (max-width: 1100px) {
  .platform-header {
    align-items: flex-start;
    flex-direction: column;
  }
  .header-actions {
    justify-content: flex-start;
  }
  .metric-grid {
    gap: 12px;
  }
  .metric-card {
    padding: 10px 12px;
  }
  .metric-value {
    font-size: 28px;
  }
}
@media (max-width: 760px) {
  .chart-grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }
  .panel {
    padding: 12px;
  }
  .updated {
    width: 100%;
  }
  .platform-panel:fullscreen {
    padding: 16px;
  }
}
@media (max-width: 600px) {
  .metric-grid {
    grid-template-columns: 1fr;
  }
  .badge {
    display: none;
  }
}
</style>
