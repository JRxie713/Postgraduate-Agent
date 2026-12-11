<template>
  <div class="sa-pipe">
    <!-- 第一段：数据从哪儿来。用一条流程条说明，不做成独立的技术页面 -->
    <ol class="pipe-flow">
      <li v-for="(stage, index) in stages" :key="stage.key" :class="['pipe-node', stage.state]">
        <span class="pipe-dot"></span>
        <div class="pipe-node-main">
          <div class="pipe-node-top">
            <strong>{{ stage.label }}</strong>
            <em>{{ stage.value }}</em>
          </div>
          <p>{{ stage.hint }}</p>
        </div>
        <span v-if="index < stages.length - 1" class="pipe-link"></span>
      </li>
    </ol>

    <!-- 第二段：两条计算引擎。这是 Flink 的落点，也是全页最该被看见的对比 -->
    <div class="pipe-engines">
      <article class="engine-card">
        <header>
          <div class="engine-title">
            <span class="engine-tag spring">主链路</span>
            <h4>Spring 5s 微批</h4>
          </div>
          <span class="engine-state online">运行中</span>
        </header>
        <dl class="engine-metrics">
          <div><dt>累计消费</dt><dd>{{ number(spring.consumedTotal) }}</dd></div>
          <div><dt>上次刷出</dt><dd>{{ spring.lastFlushAt || '—' }}</dd></div>
          <div><dt>本批院校</dt><dd>{{ number(spring.lastFlushSchools) }}</dd></div>
          <div><dt>本批事件</dt><dd>{{ number(spring.lastFlushEvents) }}</dd></div>
        </dl>
        <p class="engine-note">消费组 school-analytics-stream，@Scheduled 每 5 秒刷 MySQL + Redis。</p>
      </article>

      <article class="engine-card">
        <header>
          <div class="engine-title">
            <span class="engine-tag flink">旁路引擎</span>
            <h4>Flink 5s 窗口</h4>
          </div>
          <span :class="['engine-state', flink.online ? 'online' : 'offline']">
            {{ flink.online ? '运行中' : '未运行' }}
          </span>
        </header>
        <dl class="engine-metrics">
          <div><dt>累计处理</dt><dd>{{ number(flink.processed) }}</dd></div>
          <div><dt>窗口批数</dt><dd>{{ number(flink.windows) }}</dd></div>
          <div><dt>最近心跳</dt><dd>{{ flink.lastHeartbeat || '—' }}</dd></div>
          <div><dt>输出前缀</dt><dd class="mono">flink:heat:*</dd></div>
        </dl>
        <p class="engine-note">独立消费组 school-analytics-flink，同一批事件再算一遍，用于和主链路对账。</p>
      </article>
    </div>

    <!-- 第三段：Flink 窗口结果。没有数据时给命令，不报错 -->
    <section class="pipe-card">
      <header class="pipe-card-head">
        <div>
          <h4>Flink 最近窗口</h4>
          <p>每个窗口 5 秒，按院校汇总权重分；和上面主链路的「本批事件」是同一批数据。</p>
        </div>
        <button class="sa-btn" type="button" @click="loadWindows">刷新</button>
      </header>

      <div v-if="windows.length" class="window-list">
        <div v-for="win in windows" :key="win.window" class="window-row">
          <div class="window-meta">
            <strong>{{ win.window }}</strong>
            <span>{{ win.schools }} 所 · {{ win.events }} 条 · {{ win.totalScore }} 分</span>
          </div>
          <div class="window-items">
            <span v-for="item in win.items" :key="item.school" class="window-chip">
              {{ item.school }} <em>{{ item.score }}</em>
            </span>
          </div>
        </div>
      </div>

      <div v-else class="pipe-empty">
        <p>{{ flink.online ? '作业在跑，但最近窗口还没有数据——去择校推荐里点几所院校就会出来。' : 'Flink 作业未启动。在项目根目录执行下面的命令即可拉起：' }}</p>
        <pre v-if="!flink.online" class="pipe-code">docker run -d --name kaoyan-flink-jm --network host \
  -v /mnt/d/Postgraduate-Agent/flink-heat-job/target:/jobs \
  flink:1.18.1-scala_2.12-java17 jobmanager
docker run -d --name kaoyan-flink-tm --network host \
  flink:1.18.1-scala_2.12-java17 taskmanager
docker exec kaoyan-flink-jm flink run -d -c com.demo.flink.HeatWindowJob \
  /jobs/flink-heat-job.jar --bootstrap 127.0.0.1:9092 --redisHost 127.0.0.1</pre>
      </div>
    </section>

    <!-- 第四段：日志。它不是「运维控制台」，而是「我点一下之后系统说了什么」 -->
    <section class="pipe-card">
      <header class="pipe-card-head">
        <div>
          <h4>实时日志</h4>
          <p>结构化埋点与聚合日志的内存副本，缓冲 2000 条（当前 {{ logs.buffered || 0 }} 条）；每 3 秒刷新，点任意一行看完整原文。</p>
        </div>
        <div class="log-tools">
          <button :class="['sa-btn', { active: paused }]" type="button" @click="paused = !paused">
            {{ paused ? '继续' : '暂停' }}
          </button>
        </div>
      </header>

      <div class="log-filters">
        <div class="log-filter-group">
          <button v-for="type in eventTypes" :key="type.value"
                  :class="['log-chip', { active: eventType === type.value }]"
                  type="button"
                  @click="changeEventType(type.value)">
            {{ type.label }}
          </button>
        </div>
        <span class="log-divider"></span>
        <div class="log-filter-group">
          <button v-for="lv in levels" :key="lv.value"
                  :class="['log-chip', { active: level === lv.value }]"
                  type="button"
                  @click="changeLevel(lv.value)">
            {{ lv.label }}
          </button>
        </div>
        <span class="log-count">显示 {{ entries.length }} / 缓冲 {{ logs.buffered || 0 }} 条</span>
      </div>

      <div ref="logBox" class="log-list">
        <div v-for="entry in entries" :key="entry.seq"
             :class="['log-row', entry.level.toLowerCase(), { open: expanded === entry.seq }]"
             @click="toggleExpand(entry)">
          <div class="log-line">
            <span class="log-time">{{ timeOf(entry.timestamp) }}</span>
            <span :class="['log-level', entry.level.toLowerCase()]">{{ entry.level }}</span>
            <span v-if="entry.eventType" class="log-type">{{ entry.eventType }}</span>
            <span class="log-body">
              <template v-if="entry.eventType">
                <b>{{ entry.school || '未关联院校' }}</b>
                <span class="log-dim">{{ entry.userId || '匿名' }}</span>
                <span v-if="entry.eventId" class="log-id">{{ entry.eventId }}</span>
              </template>
              <template v-else>{{ entry.message }}</template>
            </span>
            <span class="log-caret">{{ expanded === entry.seq ? '收起' : '原文' }}</span>
          </div>
          <pre v-if="expanded === entry.seq" class="log-detail">{{ entry.detail || entry.message }}</pre>
        </div>

        <div v-if="!entries.length" class="pipe-empty">
          <p>当前筛选条件下没有日志。切回「全部 / 全部级别」，或在择校推荐里浏览一所院校，这里就会立刻出现一条 VIEW 事件。</p>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { flinkWindows, pipelineLogs, pipelineStatus } from '../api'

const status = ref({})
const windows = ref([])
const entries = ref([])
const paused = ref(false)
const eventType = ref('')
const level = ref('')
const expanded = ref(null)
const logBox = ref(null)

const eventTypes = [
  { label: '全部', value: '' },
  { label: 'VIEW', value: 'VIEW' },
  { label: 'SEARCH', value: 'SEARCH' },
  { label: 'FAVORITE', value: 'FAVORITE' },
  { label: 'COMPARE', value: 'COMPARE' },
  { label: 'STAY', value: 'STAY' }
]

const levels = [
  { label: '全部级别', value: '' },
  { label: 'INFO', value: 'INFO' },
  { label: 'WARN', value: 'WARN' },
  { label: 'ERROR', value: 'ERROR' },
  { label: 'DEBUG', value: 'DEBUG' }
]

const spring = computed(() => status.value.spring || {})
const flink = computed(() => status.value.flink || {})
const logs = computed(() => status.value.logs || {})

const stages = computed(() => [
  {
    key: 'track',
    label: '埋点上报',
    value: number(spring.value.consumedTotal) + ' 条',
    hint: '前端 track() → /api/school/events',
    state: 'done'
  },
  {
    key: 'log',
    label: '结构化日志',
    value: (logs.value.buffered || 0) + ' 条缓冲',
    hint: 'log4j2 子 logger，按事件类型分级',
    state: entries.value.length ? 'done' : 'idle'
  },
  {
    key: 'kafka',
    label: 'Kafka',
    value: '3 分区',
    hint: 'school-behavior-events，按院校名分区',
    state: 'done'
  },
  {
    key: 'flink',
    label: 'Flink 流计算',
    value: flink.value.online ? '运行中' : '未运行',
    hint: '5 秒滚动窗口，旁路消费组',
    state: flink.value.online ? 'done' : 'off'
  },
  {
    key: 'sink',
    label: 'Redis / MySQL',
    value: number(flink.value.windows) + ' 批',
    hint: '热度榜单、小时统计、分钟趋势',
    state: flink.value.windows ? 'done' : 'idle'
  }
])

let statusTimer = null
let windowTimer = null

onMounted(async () => {
  await Promise.all([loadStatus(), loadWindows()])
  statusTimer = setInterval(loadStatus, 3000)
  windowTimer = setInterval(loadWindows, 8000)
})

onBeforeUnmount(() => {
  clearInterval(statusTimer)
  clearInterval(windowTimer)
})

async function loadStatus() {
  const res = await pipelineStatus()
  if (res.code === 200) {
    status.value = res.data || {}
  }
  if (!paused.value) {
    await loadLogs()
  }
}

async function loadLogs() {
  const res = await pipelineLogs({ limit: 300, eventType: eventType.value, level: level.value })
  if (res.code !== 200) {
    return
  }
  const list = res.data || []
  const grew = list.length !== entries.value.length
  entries.value = list
  if (grew) {
    scrollToBottom()
  }
}

async function loadWindows() {
  const res = await flinkWindows(5)
  if (res.code === 200) {
    windows.value = res.data || []
  }
}

async function changeEventType(value) {
  eventType.value = value
  await loadLogs()
}

async function changeLevel(value) {
  level.value = value
  await loadLogs()
}

function toggleExpand(entry) {
  expanded.value = expanded.value === entry.seq ? null : entry.seq
}

async function scrollToBottom() {
  await nextTick()
  if (logBox.value) {
    logBox.value.scrollTop = logBox.value.scrollHeight
  }
}

function number(value) {
  const num = Number(value)
  return Number.isFinite(num) ? num : 0
}

function timeOf(epochMillis) {
  const date = new Date(epochMillis)
  const pad = (n) => String(n).padStart(2, '0')
  return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}
</script>

<style scoped>
.sa-pipe {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* ---------- 流程条 ---------- */
.pipe-flow {
  display: flex;
  align-items: stretch;
  gap: 0;
  margin: 0;
  padding: 18px 20px;
  list-style: none;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  overflow-x: auto;
}
.pipe-node {
  position: relative;
  flex: 1 1 0;
  min-width: 160px;
  display: flex;
  gap: 10px;
  padding-right: 18px;
}
.pipe-dot {
  width: 8px;
  height: 8px;
  margin-top: 6px;
  border-radius: 50%;
  flex: none;
  background: var(--color-line-strong);
}
.pipe-node.done .pipe-dot { background: var(--color-success); }
.pipe-node.idle .pipe-dot { background: var(--color-warning); }
.pipe-node.off .pipe-dot { background: var(--color-text-faint); }
.pipe-node-main { min-width: 0; }
.pipe-node-top {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.pipe-node-top strong {
  font-size: var(--text-sm);
  color: var(--color-text);
  font-weight: 600;
}
.pipe-node-top em {
  font-style: normal;
  font-size: var(--text-xs);
  color: var(--color-primary);
}
.pipe-node p {
  margin: 4px 0 0;
  font-size: 11px;
  line-height: 1.5;
  color: var(--color-text-faint);
}
.pipe-link {
  position: absolute;
  right: 10px;
  top: 10px;
  width: 12px;
  height: 1px;
  background: var(--color-line-strong);
}
.pipe-link::after {
  content: '';
  position: absolute;
  right: 0;
  top: -3px;
  border-left: 5px solid var(--color-line-strong);
  border-top: 3px solid transparent;
  border-bottom: 3px solid transparent;
}

/* ---------- 双引擎 ---------- */
.pipe-engines {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 16px;
}
.engine-card {
  padding: 18px 20px;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
}
.engine-card header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
  margin-bottom: 14px;
}
.engine-title {
  display: flex;
  align-items: center;
  gap: 8px;
}
.engine-title h4 {
  margin: 0;
  font-size: var(--text-base);
  color: var(--color-text);
}
.engine-tag {
  font-size: 10px;
  padding: 2px 6px;
  border-radius: var(--radius-sm);
  font-weight: 600;
}
.engine-tag.spring {
  background: var(--color-primary-soft);
  color: var(--color-primary);
}
.engine-tag.flink {
  background: #ecfdf5;
  color: var(--color-success);
}
.engine-state {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: var(--radius-pill);
}
.engine-state.online { background: #ecfdf5; color: var(--color-success); }
.engine-state.offline { background: var(--color-surface-sub); color: var(--color-text-faint); }
.engine-metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 16px;
  margin: 0 0 12px;
}
.engine-metrics div {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.engine-metrics dt {
  font-size: 11px;
  color: var(--color-text-faint);
}
.engine-metrics dd {
  margin: 0;
  font-size: var(--text-lg);
  font-weight: 600;
  color: var(--color-text);
}
.engine-metrics dd.mono {
  font-size: var(--text-xs);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: var(--color-text-body);
  padding-top: 4px;
}
.engine-note {
  margin: 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--color-text-faint);
}

/* ---------- 通用卡片 ---------- */
.pipe-card {
  padding: 18px 20px;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
}
.pipe-card-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 14px;
}
.pipe-card-head h4 {
  margin: 0 0 4px;
  font-size: var(--text-base);
  color: var(--color-text);
}
.pipe-card-head p {
  margin: 0;
  font-size: var(--text-xs);
  color: var(--color-text-muted);
}
.sa-btn {
  height: 30px;
  padding: 0 12px;
  border: 1px solid var(--color-line);
  border-radius: var(--radius-sm);
  background: var(--color-surface);
  color: var(--color-text-body);
  font-size: var(--text-xs);
  cursor: pointer;
  transition: background var(--dur-fast) var(--ease), border-color var(--dur-fast) var(--ease);
}
.sa-btn:hover { background: var(--color-surface-hover); border-color: var(--color-line-strong); }
.sa-btn.active { background: var(--color-primary-soft); border-color: var(--color-primary-line); color: var(--color-primary); }

/* ---------- Flink 窗口 ---------- */
.window-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.window-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  align-items: baseline;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  background: var(--color-surface-sub);
}
.window-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 180px;
}
.window-meta strong {
  font-size: var(--text-xs);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: var(--color-text-body);
}
.window-meta span {
  font-size: 11px;
  color: var(--color-text-faint);
}
.window-items {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.window-chip {
  font-size: 11px;
  padding: 3px 8px;
  border-radius: var(--radius-pill);
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  color: var(--color-text-body);
}
.window-chip em {
  font-style: normal;
  margin-left: 4px;
  color: var(--color-primary);
  font-weight: 600;
}

.pipe-empty {
  padding: 18px;
  border: 1px dashed var(--color-line-strong);
  border-radius: var(--radius-md);
  background: var(--color-surface-sub);
}
.pipe-empty p {
  margin: 0;
  font-size: var(--text-xs);
  line-height: 1.7;
  color: var(--color-text-muted);
}
.pipe-code {
  margin: 10px 0 0;
  padding: 12px;
  border-radius: var(--radius-sm);
  background: #0f172a;
  color: #cbd5e1;
  font-size: 11px;
  line-height: 1.7;
  overflow-x: auto;
}

/* ---------- 日志 ---------- */
.log-tools {
  display: flex;
  gap: 8px;
}
.log-filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.log-filter-group {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.log-divider {
  width: 1px;
  height: 16px;
  background: var(--color-line-strong);
  flex: none;
}
.log-chip {
  height: 26px;
  padding: 0 10px;
  border: 1px solid var(--color-line);
  border-radius: var(--radius-pill);
  background: var(--color-surface);
  color: var(--color-text-muted);
  font-size: 11px;
  cursor: pointer;
  transition: all var(--dur-fast) var(--ease);
}
.log-chip:hover { background: var(--color-surface-hover); }
.log-chip.active {
  background: var(--color-primary-soft);
  border-color: var(--color-primary-line);
  color: var(--color-primary);
}
.log-count {
  margin-left: auto;
  font-size: 11px;
  color: var(--color-text-faint);
}
.log-list {
  max-height: 340px;
  overflow-y: auto;
  border: 1px solid var(--color-line);
  border-radius: var(--radius-md);
  background: var(--color-surface-sub);
  padding: 6px;
}
.log-row {
  padding: 5px 8px;
  border-radius: var(--radius-sm);
  font-size: 11px;
  line-height: 1.6;
  color: var(--color-text-body);
  cursor: pointer;
  transition: background var(--dur-fast) var(--ease);
}
.log-row:hover { background: rgba(79, 70, 229, 0.04); }
.log-row.open { background: var(--color-surface); border: 1px solid var(--color-line); }
.log-line {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}
.log-time {
  flex: none;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: var(--color-text-faint);
}
.log-level {
  flex: none;
  width: 40px;
  text-align: center;
  border-radius: var(--radius-sm);
  font-size: 10px;
  font-weight: 600;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  color: var(--color-text-muted);
}
.log-level.warn { background: #fffbeb; border-color: #fde68a; color: var(--color-warning); }
.log-level.error { background: #fef2f2; border-color: #fecaca; color: var(--color-danger); }
.log-level.debug, .log-level.trace { color: var(--color-text-faint); }
.log-type {
  flex: none;
  padding: 0 6px;
  border-radius: var(--radius-sm);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-size: 10px;
  font-weight: 600;
}
.log-body {
  min-width: 0;
  display: flex;
  gap: 8px;
  align-items: baseline;
  flex-wrap: wrap;
}
.log-body b { font-weight: 600; color: var(--color-text); }
.log-dim { color: var(--color-text-faint); }
.log-id {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: var(--color-text-faint);
  font-size: 10px;
}
.log-caret {
  margin-left: auto;
  flex: none;
  font-size: 10px;
  color: var(--color-text-faint);
  border-radius: var(--radius-pill);
  padding: 1px 6px;
  transition: color var(--dur-fast) var(--ease), background var(--dur-fast) var(--ease);
}
.log-row:hover .log-caret { color: var(--color-primary); background: var(--color-primary-soft); }
.log-detail {
  margin: 8px 0 2px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: #0f172a;
  color: #cbd5e1;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 260px;
  overflow: auto;
}

@media (max-width: 900px) {
  .pipe-flow { flex-direction: column; gap: 14px; }
  .pipe-link { display: none; }
  .pipe-node { min-width: 0; padding-right: 0; }
}
</style>
