<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { currentSession, duration, sessionAction, sourceNames, startSession } from './api'

const props = defineProps({
  source: { type: String, required: true },
  businessId: { type: Number, default: null },
  subject: { type: String, default: '' },
  enabled: { type: Boolean, default: true },
  automatic: { type: Boolean, default: false },
  silent: { type: Boolean, default: false },
  stop: { type: Boolean, default: false }
})
const ownerToken = crypto.randomUUID()
const session = ref(null)
const selectedSubject = ref(props.subject)
const error = ref('')
const busy = ref(false)
const now = ref(Date.now())
const receivedAt = ref(Date.now())
let tick,
  pulse,
  disposed = false
let pending = Promise.resolve()
const running = computed(
  () => session.value?.status === 'RUNNING' && session.value?.owner_token === ownerToken
)
const elapsed = computed(
  () =>
    (session.value?.total_seconds || 0) +
    (running.value
      ? Math.min(30, Math.max(0, Math.floor((now.value - receivedAt.value) / 1000)))
      : 0)
)
function accept(row) {
  session.value = row
  receivedAt.value = Date.now()
  now.value = Date.now()
}
// Serialize lifecycle requests so a late heartbeat cannot restart a paused session.
function perform(task) {
  pending = pending.then(task, task)
  return pending
}
function start() {
  return perform(async () => {
    if (disposed || !props.enabled || props.stop || document.hidden) return
    busy.value = true
    if (session.value?.owner_token === ownerToken && session.value.status === 'PAUSED') {
      const suspended = await sessionAction(session.value.id, ownerToken, 'suspend')
      if (suspended.code !== 200) {
        busy.value = false
        error.value = suspended.message || '恢复计时失败'
        return
      }
    }
    const res = await startSession({
      source: props.source,
      businessId: props.businessId,
      subject: props.automatic ? props.subject : selectedSubject.value || props.subject,
      ownerToken
    })
    busy.value = false
    if (res.code === 200) {
      accept(res.data)
      error.value = ''
      if (disposed) await sessionAction(res.data.id, ownerToken, 'pause', true)
    } else error.value = res.message || '计时启动失败'
  })
}
function action(kind, keepalive = false) {
  return perform(async () => {
    if (
      !session.value ||
      session.value.owner_token !== ownerToken ||
      session.value.status === 'ENDED'
    )
      return
    const res = await sessionAction(session.value.id, ownerToken, kind, keepalive)
    if (res.code === 200) {
      accept(res.data)
      error.value = ''
    } else {
      error.value = `${res.message || '计时同步失败'}，已暂停本地计时，请恢复后继续`
      session.value = { ...session.value, status: 'PAUSED' }
    }
  })
}
function leave() {
  if (running.value && session.value?.owner_token === ownerToken) {
    // Start fetch synchronously during pagehide; no reliance on unload completing.
    sessionAction(session.value.id, ownerToken, 'pause', true)
  }
}
// 监听页面隐藏事件
function visibilityChanged() {
  if (document.hidden) action('pause', true)
  else if (props.automatic && !props.stop && props.enabled && session.value?.status !== 'ENDED')
    start()
}
function wentOffline() {
  if (!running.value) return
  session.value = { ...session.value, status: 'PAUSED' }
  error.value = '网络已断开，已暂停计时；恢复网络后可继续'
  action('suspend', true)
}
function wentOnline() {
  if (props.automatic && !document.hidden && !props.stop) start()
}
watch(
  () => props.stop,
  (stop) => {
    if (stop) action('end')
    else if (props.automatic) start()
  }
)
watch(
  () => props.enabled,
  (enabled) => {
    if (!enabled) action('pause')
    else if (props.automatic && !props.stop) start()
  }
)
watch(
  () => props.subject,
  async () => {
    if (props.automatic && props.source === 'PRACTICE') {
      await action('pause')
      await start()
    }
  }
)
onMounted(async () => {
  window.addEventListener('pagehide', leave)
  document.addEventListener('visibilitychange', visibilityChanged)
  window.addEventListener('offline', wentOffline)
  window.addEventListener('online', wentOnline)
  tick = setInterval(() => {
    now.value = Date.now()
  }, 1000)
  // 前端每 20 秒请求一次心跳
  pulse = setInterval(() => {
    if (running.value && !busy.value) action('heartbeat')
    else if (
      !document.hidden &&
      props.automatic &&
      props.enabled &&
      !props.stop &&
      !busy.value &&
      session.value?.status !== 'ENDED'
    )
      start()
  }, 20000)
  const res = await currentSession()
  if (disposed) return
  const row = res.data
  if (res.code !== 200) {
    error.value = res.message || '无法加载计时状态'
    return
  }
  if (row?.source === props.source && row.business_id === props.businessId) accept(row)
  if (props.automatic) start()
})
// 离开组件时清理定时器并暂停
onBeforeUnmount(() => {
  disposed = true
  clearInterval(tick)
  clearInterval(pulse)
  window.removeEventListener('pagehide', leave)
  document.removeEventListener('visibilitychange', visibilityChanged)
  window.removeEventListener('offline', wentOffline)
  window.removeEventListener('online', wentOnline)
  action(props.stop ? 'end' : 'pause', true)
})
</script>

<template>
  <aside
    v-if="!silent"
    class="study-timer"
    aria-label="学习计时器"
  >
    <div class="timer-title"
      ><span
        class="timer-dot"
        :class="{ running }"
      ></span
      ><strong>{{ sourceNames[source] }}学习计时</strong
      ><span>{{
        running ? '计时中' : session?.status === 'ENDED' ? '已结束' : '未开始 / 已暂停'
      }}</span></div
    >
    <div class="timer-controls">
      <b
        class="timer-digits"
        aria-live="off"
        >{{ duration(elapsed) }}</b
      >
      <select
        v-if="source === 'PRACTICE' && !automatic"
        v-model="selectedSubject"
        :disabled="running || (!!session && session.status !== 'ENDED')"
        aria-label="本次学习科目"
      >
        <option value="">选择科目（可选）</option
        ><option>数学</option
        ><option>英语</option
        ><option>政治</option
        ><option>专业课</option>
      </select>
      <button
        v-if="!running && !stop"
        type="button"
        :disabled="busy || !enabled"
        @click="start"
        >{{
          automatic ? '恢复自动计时' : session?.status === 'PAUSED' ? '继续计时' : '开始计时'
        }}</button
      >
      <button
        v-if="running && !automatic"
        type="button"
        @click="action('pause')"
        >暂停</button
      >
      <button
        v-if="
          session && session.owner_token === ownerToken && session.status !== 'ENDED' && !automatic
        "
        type="button"
        @click="action('end')"
        >结束并保存</button
      >
    </div>
    <p>{{
      automatic
        ? '进入作答自动计时，离开或切至后台停止累计；返回作答后自动继续。'
        : '手动开始，每 20 秒保存进度；离开本页或切至后台自动暂停。'
    }}</p>
    <p
      v-if="error"
      role="alert"
      class="timer-error"
      >{{ error }}</p
    >
  </aside>
  <p
    v-else-if="error"
    role="alert"
    class="timer-error"
    >学习时长暂未同步：{{ error }}</p
  >
</template>

<style scoped>
.study-timer {
  padding: 16px 20px;
  margin: 14px 0 20px;
  border: 1px solid var(--color-line, #dfe7ee);
  border-radius: 14px;
  background: var(--color-surface, #fff);
}
.timer-title,
.timer-controls {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.timer-title {
  font-size: 13px;
  color: var(--color-text-muted, #64748b);
}
.timer-title strong {
  color: var(--color-text, #172b4d);
}
.timer-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #94a3b8;
}
.timer-dot.running {
  background: #10b981;
  box-shadow: 0 0 0 4px #10b98118;
}
.timer-controls {
  margin-top: 12px;
}
.timer-digits {
  font-size: 28px;
  font-variant-numeric: tabular-nums;
  color: var(--color-primary, #2563eb);
  margin-right: auto;
}
.timer-controls button,
.timer-controls select {
  padding: 8px 12px;
  border-radius: 8px;
  border: 1px solid var(--color-line, #dfe7ee);
  background: #fff;
  color: var(--color-text, #172b4d);
  cursor: pointer;
}
.timer-controls button:first-of-type {
  background: var(--color-primary, #2563eb);
  color: white;
  border-color: transparent;
}
.timer-controls button:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.study-timer p {
  font-size: 12px;
  color: var(--color-text-muted, #64748b);
  margin: 10px 0 0;
}
.study-timer .timer-error {
  color: #b45309;
}
</style>
