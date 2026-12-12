<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { duration, learningSummary, saveGoal, sessionAction, sourceNames } from './api'

const emit = defineEmits(['navigate'])
const data = ref(null)
const days = ref(7)
const loading = ref(false)
const error = ref('')
const goal = ref(60)
const editingGoal = ref(false)
const saving = ref(false)
const sourceFilter = ref('')
let interval,
  disposed = false
const sourceColors = { PRACTICE: '#4968e8', INTERVIEW: '#15a88b', MOCK: '#e7a142' }
const progress = computed(() =>
  data.value
    ? Math.min(100, Math.floor((data.value.todaySeconds / (data.value.goalMinutes * 60)) * 100))
    : 0
)
const maxSeconds = computed(() =>
  Math.max(
    (data.value?.goalMinutes || 60) * 60,
    ...(data.value?.trend || []).map((x) => x.seconds),
    1
  )
)
const accuracy = computed(() =>
  data.value?.practice.answered
    ? Math.round((data.value.practice.correct / data.value.practice.answered) * 100)
    : 0
)
const records = computed(() =>
  (data.value?.records || []).filter((x) => !sourceFilter.value || x.source === sourceFilter.value)
)
const navigation = { PRACTICE: 'practice', INTERVIEW: 'interview', MOCK: 'mock' }
const todayKey = () => new Date(Date.now() + 8 * 3600000).toISOString().slice(0, 10)
const calendarMonth = ref(todayKey().slice(0, 7))
const calendarTitle = computed(() => {
  const [year, month] = calendarMonth.value.split('-').map(Number)
  return `${year} 年 ${month} 月`
})
const calendarCells = computed(() => {
  const [year, month] = calendarMonth.value.split('-').map(Number)
  const firstWeekday = new Date(year, month - 1, 1).getDay()
  const count = new Date(year, month, 0).getDate()
  const totals = new Map((data.value?.calendar || []).map((day) => [day.date, day]))
  const cells = Array.from({ length: firstWeekday }, (_, i) => ({
    key: `before-${i}`,
    blank: true
  }))
  for (let day = 1; day <= count; day++) {
    const date = `${calendarMonth.value}-${String(day).padStart(2, '0')}`
    const value = totals.get(date)
    cells.push({
      key: date,
      day,
      seconds: value?.seconds || 0,
      achieved: !!value?.achieved,
      today: date === todayKey(),
      future: date > todayKey()
    })
  }
  while (cells.length % 7) cells.push({ key: `after-${cells.length}`, blank: true })
  return cells
})
const subjectTotal = computed(() =>
  (data.value?.subjects || []).reduce((sum, subject) => sum + Number(subject.seconds), 0)
)
const subjectMax = computed(() =>
  Math.max(1, ...(data.value?.subjects || []).map((subject) => Number(subject.seconds)))
)
const subjectColors = ['#5965e9', '#21aa93', '#efa640', '#9a7ae8', '#4ca6d9']
async function shiftCalendar(step) {
  if (loading.value) return
  const [year, month] = calendarMonth.value.split('-').map(Number)
  const next = new Date(year, month - 1 + step, 1)
  calendarMonth.value = `${next.getFullYear()}-${String(next.getMonth() + 1).padStart(2, '0')}`
  await load()
}
function minutes(seconds) {
  return (Number(seconds || 0) / 60).toFixed(1).replace(/\.0$/, '')
}
function dateTime(ms) {
  return new Date(Number(ms)).toLocaleString('zh-CN', {
    timeZone: 'Asia/Shanghai',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  })
}
function stateLabel(status) {
  return { RUNNING: '计时中', PAUSED: '已暂停', ENDED: '已结束' }[status] || status
}
async function load() {
  if (loading.value || document.hidden) return
  loading.value = true
  try {
    const res = await learningSummary(days.value, calendarMonth.value)
    if (disposed) return
    if (res.code !== 200) {
      error.value = res.message || '学习数据加载失败'
      return
    }
    data.value = res.data
    if (!editingGoal.value) goal.value = res.data.goalMinutes
    error.value = ''
  } catch {
    error.value = '学习数据加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
async function changeDays(value) {
  days.value = value
  await load()
}
async function updateGoal() {
  if (saving.value) return
  saving.value = true
  try {
    const res = await saveGoal(Number(goal.value))
    if (res.code !== 200) {
      error.value = res.message
      return
    }
    editingGoal.value = false
    await load()
  } finally {
    saving.value = false
  }
}
async function finishCurrent() {
  const current = data.value?.current
  if (!current || saving.value) return
  saving.value = true
  try {
    const res = await sessionAction(current.id, current.owner_token, 'end')
    if (res.code !== 200) error.value = res.message
    else await load()
  } finally {
    saving.value = false
  }
}
onMounted(() => {
  load()
  interval = setInterval(load, 15000)
  document.addEventListener('visibilitychange', load)
})
onBeforeUnmount(() => {
  disposed = true
  clearInterval(interval)
  document.removeEventListener('visibilitychange', load)
})
</script>

<template>
  <section class="learning-center">
    <header class="lc-head">
      <div
        ><p class="lc-eyebrow">每一段投入，都看得见</p><h2>学习中心</h2
        ><p class="lc-muted">练习、复试与模考，汇成你的学习轨迹。</p></div
      >
      <button
        class="lc-button secondary"
        :disabled="loading"
        @click="load"
        >{{ loading ? '更新中…' : '刷新数据' }}</button
      >
    </header>
    <p
      v-if="error"
      class="lc-alert"
      role="alert"
      >{{ error }} <button @click="load">重试</button></p
    >
    <p
      v-if="!data && !error"
      class="lc-empty"
      >正在整理你的学习记录…</p
    >
    <template v-if="data">
      <div class="lc-overview">
        <article class="lc-card lc-today">
          <div
            ><span class="lc-label">今日学习时长</span
            ><h3>{{ minutes(data.todaySeconds) }}<small>分钟</small></h3
            ><p>已保存的有效学习时间 · 北京时间</p></div
          >
          <div
            class="lc-progress"
            :style="{ '--progress': `${progress}%` }"
            ><div
              ><strong>{{ progress }}%</strong><span>今日目标</span></div
            ></div
          >
          <div class="lc-goal"
            ><span>{{
              data.achieved
                ? '✓ 今日已自动打卡'
                : `距离目标还差 ${minutes(Math.max(0, data.goalMinutes * 60 - data.todaySeconds))} 分钟`
            }}</span
            ><button @click="editingGoal = !editingGoal"
              >目标 {{ data.goalMinutes }} 分钟 · 修改</button
            ></div
          >
          <form
            v-if="editingGoal"
            class="lc-goal-form"
            @submit.prevent="updateGoal"
            ><label
              >每日目标
              <input
                v-model.number="goal"
                type="number"
                min="1"
                max="720"
                required
              />
              分钟</label
            ><button
              class="lc-button"
              :disabled="saving"
              >保存</button
            ><p>日历和连续天数按当前目标重新计算。</p></form
          >
        </article>
        <article class="lc-card lc-small"
          ><span class="lc-label">连续达标</span><h3>{{ data.streak }}<small>天</small></h3
          ><p>坚持一点，积累更多</p></article
        >
        <article class="lc-card lc-small"
          ><span class="lc-label">累计学习</span
          ><h3>{{ (data.totalSeconds / 3600).toFixed(1) }}<small>小时</small></h3
          ><p>来自新版计时记录</p></article
        >
        <article class="lc-card lc-small"
          ><span class="lc-label">今日练习正确率</span
          ><h3>{{ data.practice.answered ? accuracy + '%' : '—' }}</h3
          ><p>{{ data.practice.correct }} / {{ data.practice.answered }} 题回答正确</p></article
        >
      </div>

      <article
        v-if="data.current"
        class="lc-current"
      >
        <div
          ><span
            class="lc-live"
            :class="{ paused: data.current.status !== 'RUNNING' }"
          ></span
          ><strong
            >{{ sourceNames[data.current.source] }} · {{ stateLabel(data.current.status) }}</strong
          ><p>本次已保存 {{ duration(data.current.total_seconds) }}，返回对应页面可继续。</p></div
        >
        <div class="lc-actions"
          ><button
            class="lc-button"
            @click="emit('navigate', navigation[data.current.source])"
            >返回学习</button
          ><button
            class="lc-button secondary"
            :disabled="saving"
            @click="finishCurrent"
            >结束本次计时</button
          ></div
        >
      </article>
      <div
        v-else
        class="lc-start"
        ><span>准备好开始今天的学习了吗？</span
        ><button
          v-for="(name, source) in sourceNames"
          :key="source"
          @click="emit('navigate', navigation[source])"
          >{{ name }} →</button
        ></div
      >

      <div class="lc-grid">
        <article class="lc-card lc-combined lc-achievements">
          <div class="lc-card-head lc-combined-head">
            <div><h3>学习投入与成果</h3><p class="lc-muted">学习时间花在哪里，收获了什么</p></div>
            <div
              class="lc-toggle"
              aria-label="科目投入统计范围"
              ><button
                v-for="range in [7, 30]"
                :key="range"
                :class="{ active: days === range }"
                :disabled="loading"
                @click="changeDays(range)"
                >{{ range }} 天</button
              ></div
            >
          </div>
          <div class="lc-results lc-unified-results">
            <div
              ><span>学习任务</span
              ><strong
                >{{ data.tasks.done }}
                <small
                  >已完成 / {{ Number(data.tasks.done) + Number(data.tasks.todo) }}</small
                ></strong
              ></div
            >
            <div
              ><span>完成面试</span
              ><strong
                >{{ data.interviews.completed }}
                <small
                  >场 · 均分 {{ Number(data.interviews.averageScore).toFixed(1) }}</small
                ></strong
              ></div
            >
            <div class="lc-exam-result"
              ><h4>最近模考成绩</h4>
              <div
                v-if="data.mockScores.length"
                class="lc-scores"
              >
                <div
                  v-for="exam in [...data.mockScores].reverse()"
                  :key="exam.id"
                  ><strong>{{ exam.score ?? '—' }}</strong
                  ><span>#{{ exam.id }}</span></div
                >
              </div>
              <p
                v-else
                class="lc-muted"
                >完成一次独立模考，查看你的成绩轨迹。</p
              ></div
            ></div
          >
          <div class="lc-analysis-grid">
            <section
              class="lc-source-section"
              aria-label="今日学习构成"
              ><h4 class="lc-section-title">今日学习构成</h4
              ><div class="lc-source-list"
                ><div
                  v-for="(name, source) in sourceNames"
                  :key="source"
                  class="lc-source"
                  ><div
                    ><span :style="{ background: sourceColors[source] }"></span><b>{{ name }}</b
                    ><strong
                      >{{
                        minutes(data.sources.find((x) => x.source === source)?.seconds || 0)
                      }}
                      分钟</strong
                    ></div
                  ><div class="lc-track"
                    ><i
                      :style="{
                        width: `${data.todaySeconds ? ((data.sources.find((x) => x.source === source)?.seconds || 0) / data.todaySeconds) * 100 : 0}%`,
                        background: sourceColors[source]
                      }"
                    ></i></div></div></div
              ><p
                v-if="!data.todaySeconds"
                class="lc-muted"
                >开始计时后，这里会显示今天的学习分布。</p
              ></section
            >
            <section
              class="lc-subject-section"
              aria-label="科目投入"
              ><div class="lc-subject-heading"
                ><h4>近 {{ days }} 天科目投入</h4
                ><span class="lc-muted">共 {{ minutes(subjectTotal) }} 分钟</span></div
              >
              <div
                v-if="data.subjects.length"
                class="lc-subject-chart"
                role="list"
                :aria-label="`近 ${days} 天各科目学习时长`"
              >
                <div
                  v-for="(subject, index) in data.subjects"
                  :key="subject.subject"
                  class="lc-subject-row"
                  role="listitem"
                  :title="`${subject.subject}：${minutes(subject.seconds)} 分钟`"
                >
                  <span class="lc-subject-name">{{ subject.subject }}</span>
                  <div class="lc-subject-track"
                    ><span
                      :style="{
                        width: `${(Number(subject.seconds) / subjectMax) * 100}%`,
                        background: subjectColors[index % subjectColors.length]
                      }"
                    ></span
                  ></div>
                  <div class="lc-subject-value"
                    ><b>{{ minutes(subject.seconds) }} <small>分钟</small></b
                    ><span
                      >{{
                        subjectTotal
                          ? ((Number(subject.seconds) / subjectTotal) * 100).toFixed(1)
                          : 0
                      }}%</span
                    ></div
                  >
                </div>
              </div>
              <p
                v-else
                class="lc-muted"
                >暂无科目学习记录。</p
              ></section
            >
          </div>
        </article>

        <article class="lc-card lc-combined lc-history">
          <div class="lc-combined-head"
            ><h3>学习轨迹</h3><p class="lc-muted">查看学习节奏，记录每一个达标的日子</p></div
          >
          <div class="lc-history-grid">
            <section
              class="lc-trend"
              aria-label="学习时长趋势"
              ><div class="lc-card-head"
                ><div><h4 class="lc-section-title">学习时长趋势</h4></div
                ><div class="lc-toggle"
                  ><button
                    v-for="range in [7, 30]"
                    :key="range"
                    :class="{ active: days === range }"
                    :disabled="loading"
                    @click="changeDays(range)"
                    >{{ range }} 天</button
                  ></div
                ></div
              >
              <div
                class="lc-chart"
                role="img"
                :aria-label="`近 ${days} 天学习时长柱状图`"
              >
                <div
                  v-for="point in data.trend"
                  :key="point.date"
                  class="lc-column"
                  :title="`${point.date}：${minutes(point.seconds)} 分钟${point.achieved ? '，已达标' : ''}`"
                >
                  <div class="lc-bar-track"
                    ><span
                      class="lc-bar"
                      :class="{ achieved: point.achieved }"
                      :style="{
                        height: `${Math.max(point.seconds ? 2 : 0, (point.seconds / maxSeconds) * 100)}%`
                      }"
                    ></span></div
                  ><small>{{
                    days === 7 || point.date.endsWith('01') || point === data.trend.at(-1)
                      ? point.date.slice(5)
                      : '·'
                  }}</small>
                </div>
              </div>
              <div class="lc-chart-foot"
                ><span
                  >峰值 {{ minutes(Math.max(...data.trend.map((x) => x.seconds), 0)) }} 分钟</span
                ><span>绿色表示达到每日目标 · 悬停查看具体时长</span></div
              ></section
            >
            <section
              class="lc-checkin-calendar"
              aria-label="学习打卡日历"
              ><h4 class="lc-section-title">学习打卡日历</h4>
              <p class="lc-muted">达到每日 {{ data.goalMinutes }} 分钟目标，自动点亮一天。</p>
              <div class="lc-month-head">
                <strong>{{ calendarTitle }}</strong>
                <nav
                  class="lc-month-nav"
                  aria-label="打卡日历月份切换"
                >
                  <button
                    type="button"
                    :disabled="loading"
                    aria-label="上个月"
                    @click="shiftCalendar(-1)"
                    >‹</button
                  >
                  <button
                    type="button"
                    :disabled="loading"
                    aria-label="下个月"
                    @click="shiftCalendar(1)"
                    >›</button
                  >
                </nav>
              </div>
              <div
                class="lc-month-week"
                aria-hidden="true"
                ><span
                  v-for="weekday in ['日', '一', '二', '三', '四', '五', '六']"
                  :key="weekday"
                  >{{ weekday }}</span
                ></div
              >
              <div
                class="lc-month-grid"
                :aria-label="`${calendarTitle}学习打卡记录`"
              >
                <div
                  v-for="cell in calendarCells"
                  :key="cell.key"
                  class="lc-month-day"
                  :class="{
                    blank: cell.blank,
                    today: cell.today,
                    achieved: cell.achieved,
                    future: cell.future
                  }"
                  :title="
                    cell.blank
                      ? undefined
                      : `${cell.key}：${minutes(cell.seconds)} 分钟${cell.achieved ? '，已达标打卡' : cell.future ? '' : '，未达标'}`
                  "
                >
                  <template v-if="!cell.blank"
                    ><span>{{ cell.day }}</span
                    ><i
                      v-if="cell.achieved"
                      class="lc-checkin-dot"
                    ></i
                  ></template>
                </div>
              </div>
              <div class="lc-calendar-legend"
                ><span><i></i> 已达成每日目标</span
                ><span class="lc-today-legend">描边为今天</span></div
              ></section
            >
          </div>
        </article>

        <article class="lc-card lc-records"
          ><div class="lc-card-head"
            ><div
              ><h3>最近学习记录</h3><p class="lc-muted">最近 20 次计时 · 暂停时间不计入学习</p></div
            ><select
              v-model="sourceFilter"
              aria-label="按学习来源筛选"
              ><option value="">全部来源</option
              ><option
                v-for="(name, source) in sourceNames"
                :key="source"
                :value="source"
                >{{ name }}</option
              ></select
            ></div
          ><div class="lc-table-wrap"
            ><table
              ><thead
                ><tr
                  ><th>学习来源</th><th>科目</th><th>开始时间</th><th>有效时长</th><th>状态</th
                  ><th>学习入口</th></tr
                ></thead
              ><tbody
                ><tr
                  v-for="record in records"
                  :key="record.id"
                  ><td
                    ><span
                      class="lc-source-pill"
                      :style="{ color: sourceColors[record.source] }"
                      >{{ sourceNames[record.source] }}</span
                    ><small v-if="record.business_id"> #{{ record.business_id }}</small></td
                  ><td>{{ record.subject || '未分类' }}</td
                  ><td>{{ dateTime(record.started_ms) }}</td
                  ><td class="lc-tabular">{{ duration(record.total_seconds) }}</td
                  ><td>{{ stateLabel(record.status) }}</td
                  ><td
                    ><button
                      class="lc-link"
                      @click="emit('navigate', navigation[record.source])"
                      >前往 →</button
                    ></td
                  ></tr
                ></tbody
              ></table
            ></div
          ><p
            v-if="!records.length"
            class="lc-empty"
            >还没有学习记录，去练习页开启你的第一次计时。</p
          ></article
        >

        <article class="lc-card lc-ranking"
          ><h3>今日学习榜</h3><p class="lc-muted">仅统计系统计时 · 每日重新开始</p
          ><ol v-if="data.ranking.length"
            ><li
              v-for="(person, index) in data.ranking"
              :key="person.user_id"
              ><span class="lc-rank-no">{{ index + 1 }}</span
              ><b>{{ person.name || `同学 ${person.user_id}` }}</b
              ><span>{{ minutes(person.seconds) }} 分钟</span></li
            ></ol
          ><p
            v-else
            class="lc-empty"
            >今天的学习榜等你点亮。</p
          ></article
        >
      </div>
      <footer class="lc-footer"
        ><span>最后更新 {{ new Date(data.updatedAt).toLocaleTimeString('zh-CN') }} · 自动刷新</span
        ><span>{{
          data.pendingEvents
            ? `学习记录已保存，${data.pendingEvents} 条统计事件同步中`
            : '统计已同步'
        }}</span></footer
      >
    </template>
  </section>
</template>

<style scoped>
.learning-center {
  --lc-primary: var(--color-primary, #4968e8);
  --lc-line: var(--color-line, #e6eaf1);
  --lc-muted: var(--color-text-muted, #7b879b);
  color: var(--color-text, #1e293b);
  max-width: 1440px;
  margin: auto;
}
.lc-head,
.lc-card-head,
.lc-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.lc-head {
  margin-bottom: 24px;
}
.lc-head h2 {
  font-size: 28px;
  letter-spacing: -1px;
  margin: 4px 0 8px;
}
.lc-eyebrow {
  font-size: 12px;
  color: var(--lc-primary);
  margin: 0;
  letter-spacing: 2px;
}
.lc-muted {
  color: var(--lc-muted);
  font-size: 12px;
  line-height: 1.7;
}
.lc-head p {
  margin-bottom: 0;
}
.lc-button {
  padding: 9px 16px;
  background: var(--lc-primary);
  color: #fff;
  border: 1px solid transparent;
  border-radius: 9px;
  cursor: pointer;
  font-size: 13px;
}
.lc-button.secondary {
  background: #fff;
  border-color: var(--lc-line);
  color: var(--color-text, #334155);
}
button:disabled {
  opacity: 0.55;
  cursor: wait;
}
.lc-overview {
  display: grid;
  grid-template-columns: 2fr repeat(3, 1fr);
  gap: 16px;
  margin-bottom: 20px;
}
.lc-card {
  background: #fff;
  border: 1px solid var(--lc-line);
  border-radius: 16px;
  padding: 23px;
  min-width: 0;
}
.lc-card h3 {
  margin: 0 0 9px;
  font-size: 15px;
}
.lc-card h4 {
  font-size: 12px;
  margin: 24px 0 12px;
  color: var(--lc-muted);
  font-weight: 500;
}
.lc-card p {
  margin: 0 0 12px;
}
.lc-label {
  font-size: 12px;
  color: var(--lc-muted);
}
.lc-today {
  display: grid;
  grid-template-columns: 1fr auto;
  gap: 14px;
  background: linear-gradient(125deg, #f5f7ff, #fff 85%);
  border-color: #dce3ff;
}
.lc-today h3,
.lc-small h3 {
  font-size: 36px;
  margin: 14px 0 10px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
  letter-spacing: -1px;
}
.lc-today h3 small,
.lc-small h3 small {
  font-size: 13px;
  margin-left: 6px;
  color: var(--lc-muted);
  font-weight: 400;
  letter-spacing: 0;
}
.lc-today p,
.lc-small p {
  font-size: 12px;
  color: var(--lc-muted);
  line-height: 1.7;
  margin: 0;
}
.lc-progress {
  width: 91px;
  height: 91px;
  border-radius: 50%;
  background: conic-gradient(var(--lc-primary) var(--progress), #e9edfc 0);
  padding: 7px;
  align-self: center;
}
.lc-progress > div {
  height: 100%;
  border-radius: 50%;
  background: #fff;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  gap: 5px;
}
.lc-progress strong {
  font-size: 22px;
  color: var(--lc-primary);
}
.lc-progress span {
  font-size: 10px;
  color: var(--lc-muted);
}
.lc-goal {
  grid-column: 1/-1;
  border-top: 1px solid #e1e7f9;
  padding-top: 13px;
  display: flex;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 11px;
  color: var(--lc-primary);
}
.lc-goal button,
.lc-link {
  border: 0;
  background: none;
  color: var(--lc-primary);
  padding: 0;
  cursor: pointer;
  font-size: 12px;
}
.lc-goal-form {
  grid-column: 1/-1;
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;
  font-size: 12px;
}
.lc-goal-form input {
  width: 65px;
  padding: 7px;
  border: 1px solid var(--lc-line);
  border-radius: 6px;
}
.lc-goal-form p {
  flex-basis: 100%;
}
.lc-small {
  display: flex;
  flex-direction: column;
  justify-content: center;
}
.lc-current,
.lc-start {
  padding: 18px 23px;
  background: #eef7f5;
  border: 1px solid #d4e9e4;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
  font-size: 13px;
}
.lc-current p {
  margin: 8px 0 0;
  color: #568174;
  font-size: 12px;
}
.lc-live {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #10b981;
  margin-right: 9px;
}
.lc-live.paused {
  background: #e7a142;
}
.lc-start {
  background: #f8f9fc;
  border-color: var(--lc-line);
  justify-content: flex-start;
  flex-wrap: wrap;
}
.lc-start span {
  margin-right: auto;
}
.lc-start button {
  border: 0;
  background: none;
  color: var(--lc-primary);
  font-size: 12px;
  cursor: pointer;
}
.lc-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(0, 1fr);
  gap: 20px;
}
.lc-toggle {
  display: flex;
  background: #f1f4f9;
  border-radius: 8px;
  padding: 3px;
  flex-shrink: 0;
}
.lc-toggle button {
  border: 0;
  background: transparent;
  color: var(--lc-muted);
  padding: 5px 10px;
  border-radius: 6px;
  cursor: pointer;
  font-size: 11px;
}
.lc-toggle button.active {
  background: #fff;
  color: var(--lc-primary);
  box-shadow: 0 1px 4px #172b4d0d;
}
.lc-chart {
  display: flex;
  gap: clamp(3px, 1vw, 12px);
  height: 185px;
  margin-top: 25px;
  padding: 0 3px;
  border-bottom: 1px solid var(--lc-line);
}
.lc-column {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}
.lc-bar-track {
  height: 155px;
  width: 100%;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  border-bottom: 1px solid #f2f4f8;
}
.lc-bar {
  width: 100%;
  max-width: 32px;
  background: #b8c4fa;
  border-radius: 5px 5px 0 0;
  transition: height 0.3s;
}
.lc-bar.achieved {
  background: #15a88b;
}
.lc-column small {
  font-size: 10px;
  color: var(--lc-muted);
  white-space: nowrap;
}
.lc-chart-foot {
  display: flex;
  justify-content: space-between;
  gap: 15px;
  margin-top: 16px;
  font-size: 11px;
  color: var(--lc-muted);
  flex-wrap: wrap;
}
.lc-source-list {
  display: grid;
  gap: 24px;
  margin-top: 29px;
}
.lc-source > div:first-child {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  margin-bottom: 10px;
}
.lc-source span {
  width: 8px;
  height: 8px;
  border-radius: 3px;
}
.lc-source b {
  font-weight: 500;
}
.lc-source strong {
  margin-left: auto;
  font-weight: 600;
}
.lc-track {
  height: 7px;
  background: #f0f3f8;
  border-radius: 5px;
  overflow: hidden;
}
.lc-track i {
  display: block;
  height: 100%;
  border-radius: 5px;
}
.lc-results {
  display: grid;
  gap: 15px;
  margin-top: 23px;
}
.lc-results > div {
  display: flex;
  justify-content: space-between;
  border-bottom: 1px solid #f1f4f8;
  padding-bottom: 14px;
  font-size: 12px;
}
.lc-results strong {
  font-size: 20px;
  font-weight: 600;
}
.lc-results small {
  font-size: 11px;
  color: var(--lc-muted);
  font-weight: 400;
}
.lc-scores {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}
.lc-scores > div {
  background: #f5f7fc;
  min-width: 44px;
  padding: 10px;
  border-radius: 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
}
.lc-scores strong {
  font-size: 17px;
  color: var(--lc-primary);
}
.lc-scores span {
  font-size: 10px;
  color: var(--lc-muted);
}
.lc-card select {
  padding: 7px;
  border: 1px solid var(--lc-line);
  border-radius: 7px;
  background: #fff;
  font-size: 12px;
  color: inherit;
}
.lc-table-wrap {
  overflow: auto;
  margin-top: 18px;
}
.lc-records table {
  width: 100%;
  border-collapse: collapse;
  text-align: left;
  font-size: 12px;
  white-space: nowrap;
}
.lc-records th {
  font-size: 10px;
  color: var(--lc-muted);
  font-weight: 500;
  padding: 12px 9px;
  background: #f8f9fc;
}
.lc-records td {
  padding: 14px 9px;
  border-bottom: 1px solid #f1f4f8;
}
.lc-source-pill {
  font-weight: 500;
}
.lc-tabular {
  font-variant-numeric: tabular-nums;
}
.lc-records td small {
  font-size: 10px;
  color: var(--lc-muted);
}
.lc-ranking ol {
  padding: 0;
  margin: 20px 0 0;
  list-style: none;
}
.lc-ranking li {
  display: flex;
  align-items: center;
  gap: 13px;
  padding: 12px 0;
  border-bottom: 1px solid #f1f4f8;
  font-size: 12px;
}
.lc-rank-no {
  width: 24px;
  height: 24px;
  background: #f2f5fa;
  display: grid;
  place-items: center;
  border-radius: 7px;
  color: var(--lc-muted);
  font-size: 11px;
}
.lc-ranking li:nth-child(-n + 3) .lc-rank-no {
  background: #edf0fe;
  color: var(--lc-primary);
}
.lc-ranking li b {
  font-weight: 500;
}
.lc-ranking li > span:last-child {
  margin-left: auto;
  color: var(--lc-muted);
}
.lc-empty {
  text-align: center;
  color: var(--lc-muted);
  padding: 35px 12px;
  font-size: 13px;
}
.lc-alert {
  padding: 14px;
  background: #fff4e5;
  border-radius: 10px;
  color: #985a16;
  font-size: 13px;
}
.lc-alert button {
  border: 0;
  background: none;
  color: inherit;
  text-decoration: underline;
  cursor: pointer;
}
.lc-footer {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  font-size: 11px;
  color: var(--lc-muted);
  padding: 23px 3px;
}
.lc-footer p {
  flex-basis: 100%;
  margin: 0;
  line-height: 1.7;
}
@media (min-width: 1200px) {
  .lc-ranking {
    align-self: start;
  }
}
@media (max-width: 1100px) {
  .lc-overview {
    grid-template-columns: repeat(3, 1fr);
  }
  .lc-today {
    grid-column: 1/-1;
  }
  .lc-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-width: 600px) {
  .lc-card {
    padding: 17px;
  }
  .lc-overview {
    gap: 8px;
  }
  .lc-small h3 {
    font-size: 25px;
  }
  .lc-small h3 small {
    font-size: 10px;
  }
  .lc-small p {
    font-size: 10px;
  }
  .lc-label {
    font-size: 11px;
  }
  .lc-current {
    align-items: flex-start;
    flex-direction: column;
  }
  .lc-head h2 {
    font-size: 24px;
  }
  .lc-card-head {
    gap: 8px;
  }
  .lc-chart {
    gap: 4px;
  }
  .lc-column small {
    font-size: 8px;
  }
  .lc-actions {
    flex-wrap: wrap;
  }
  .lc-small {
    padding: 12px;
  }
  .lc-today h3 {
    font-size: 35px;
  }
}

.lc-achievements .lc-results {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 24px;
  margin-top: 24px;
}
.lc-achievements .lc-results > div {
  flex-direction: column;
  gap: 12px;
  padding: 0 0 20px;
}
.lc-achievements .lc-results strong {
  font-size: 28px;
  font-variant-numeric: tabular-nums;
}
.lc-subject-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 24px 0 16px;
}
.lc-subject-heading h4 {
  margin: 0;
}
.lc-subject-heading > span {
  font-size: 11px;
}
.lc-subject-chart {
  display: grid;
  gap: 18px;
  max-height: 280px;
  overflow: auto;
  padding: 0 4px 5px 0;
}
.lc-subject-row {
  display: grid;
  grid-template-columns: minmax(60px, 100px) minmax(40px, 1fr) 90px;
  align-items: center;
  gap: 16px;
  font-size: 12px;
}
.lc-subject-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--color-text, #334155);
}
.lc-subject-track {
  height: 12px;
  border-radius: 5px;
  background: #f0f3f9;
  overflow: hidden;
}
.lc-subject-track > span {
  display: block;
  height: 100%;
  min-width: 2px;
  border-radius: 5px;
  transition: width 0.3s ease;
}
.lc-subject-value {
  display: flex;
  align-items: flex-end;
  flex-direction: column;
  gap: 4px;
  font-variant-numeric: tabular-nums;
}
.lc-subject-value b {
  font-size: 12px;
  font-weight: 600;
}
.lc-subject-value small,
.lc-subject-value > span {
  font-size: 10px;
  color: var(--lc-muted);
  font-weight: 400;
}
.lc-checkin-calendar {
  align-self: start;
}
.lc-checkin-calendar > h3 {
  margin-bottom: 10px;
}
.lc-checkin-calendar > p {
  margin-bottom: 24px;
}
.lc-month-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 22px;
}
.lc-month-head strong {
  font-size: 19px;
  font-weight: 650;
  letter-spacing: -0.3px;
}
.lc-month-nav {
  display: flex;
  gap: 8px;
}
.lc-month-nav button {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  font-size: 25px;
  line-height: 1;
  color: #71809a;
  cursor: pointer;
}
.lc-month-nav button:hover {
  background: #f0f3fb;
  color: var(--lc-primary);
}
.lc-month-week,
.lc-month-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 4px;
}
.lc-month-week {
  margin-bottom: 10px;
}
.lc-month-week > span {
  text-align: center;
  font-size: 11px;
  color: #97a0b2;
  padding: 3px 0;
}
.lc-month-day {
  position: relative;
  display: grid;
  place-items: center;
  aspect-ratio: 1;
  max-height: 44px;
  border-radius: 9px;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-body, #475569);
  border: 1px solid transparent;
}
.lc-month-day.blank {
  visibility: hidden;
}
.lc-month-day.future {
  color: #a5adbc;
}
.lc-month-day.today {
  border-color: var(--lc-primary);
  color: var(--lc-primary);
  font-weight: 650;
}
.lc-month-day.achieved {
  background: var(--lc-primary);
  color: white;
  font-weight: 650;
  border-color: var(--lc-primary);
}
.lc-checkin-dot {
  position: absolute;
  bottom: 4px;
  width: 3px;
  height: 3px;
  background: #fff;
  border-radius: 50%;
}
.lc-calendar-legend {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 24px;
  font-size: 10px;
  color: var(--lc-muted);
  flex-wrap: wrap;
}
.lc-calendar-legend > span:first-child {
  display: flex;
  align-items: center;
  gap: 6px;
}
.lc-calendar-legend i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--lc-primary);
}
@media (max-width: 600px) {
  .lc-subject-row {
    grid-template-columns: 60px minmax(40px, 1fr) 76px;
    gap: 9px;
  }
  .lc-achievements .lc-results {
    gap: 14px;
  }
  .lc-achievements .lc-results strong {
    font-size: 24px;
  }
  .lc-month-day {
    max-height: 42px;
  }
  .lc-month-head strong {
    font-size: 18px;
  }
}

.lc-combined {
  grid-column: 1/-1;
  width: 100%;
  max-width: 1180px;
  justify-self: center;
  box-sizing: border-box;
}
.lc-overview {
  width: 100%;
  max-width: 1180px;
  margin-left: auto;
  margin-right: auto;
  box-sizing: border-box;
}
.lc-overview > .lc-card {
  padding: 16px 20px;
}
.lc-overview .lc-today {
  gap: 10px;
}
.lc-overview .lc-today h3,
.lc-overview .lc-small h3 {
  margin: 8px 0 6px;
  font-size: 32px;
}
.lc-overview .lc-progress {
  width: 76px;
  height: 76px;
  padding: 6px;
}
.lc-overview .lc-progress strong {
  font-size: 20px;
}
.lc-overview .lc-goal {
  padding-top: 9px;
}
@media (max-width: 600px) {
  .lc-overview > .lc-card {
    padding: 12px;
  }
  .lc-overview .lc-small h3 {
    font-size: 25px;
  }
  .lc-overview .lc-today h3 {
    font-size: 30px;
  }
}
.lc-combined-head {
  margin-bottom: 22px;
}
.lc-combined-head h3 {
  font-size: 16px;
  margin-bottom: 7px;
}
.lc-combined-head p {
  margin: 0;
}
.lc-combined .lc-unified-results {
  grid-template-columns: 1fr 1fr 1.4fr;
  gap: 24px;
  margin: 0 0 22px;
  padding-bottom: 22px;
  border-bottom: 1px solid var(--lc-line);
}
.lc-combined .lc-unified-results > div {
  border-bottom: 0;
  padding: 0;
  justify-content: center;
}
.lc-combined .lc-unified-results > div + div {
  border-left: 1px solid var(--lc-line);
  padding-left: 24px;
}
.lc-unified-results .lc-exam-result {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}
.lc-unified-results .lc-exam-result h4 {
  margin: 0;
  font-size: 12px;
  color: var(--lc-muted);
  font-weight: 400;
}
.lc-unified-results .lc-exam-result p {
  margin: 0;
  font-size: 11px;
}
.lc-unified-results .lc-scores {
  gap: 6px;
}
.lc-unified-results .lc-scores > div {
  min-width: 35px;
  padding: 6px 9px;
}
.lc-unified-results .lc-scores strong {
  font-size: 16px;
}
.lc-analysis-grid {
  display: grid;
  grid-template-columns: 1fr 1.35fr;
  gap: 32px;
}
.lc-subject-section {
  padding-left: 32px;
  border-left: 1px solid var(--lc-line);
  min-width: 0;
}
.lc-combined .lc-section-title {
  margin: 0 0 15px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text, #334155);
}
.lc-combined .lc-subject-heading {
  margin: 0 0 18px;
}
.lc-combined .lc-subject-heading h4 {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text, #334155);
}
.lc-combined .lc-source-list {
  gap: 20px;
  margin: 20px 0 0;
}
.lc-combined .lc-source-section > .lc-muted {
  margin-top: 14px;
}
.lc-history-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.65fr) minmax(250px, 1fr);
  gap: 30px;
  align-items: start;
}
.lc-history .lc-checkin-calendar {
  padding-left: 30px;
  border-left: 1px solid var(--lc-line);
}
.lc-history .lc-chart {
  height: 210px;
  margin-top: 28px;
}
.lc-history .lc-bar-track {
  height: 180px;
}
.lc-history .lc-checkin-calendar > p {
  font-size: 11px;
  margin-bottom: 16px;
}
.lc-history .lc-month-head {
  margin-bottom: 15px;
}
.lc-history .lc-month-head strong {
  font-size: 17px;
}
.lc-history .lc-calendar-legend {
  margin-top: 16px;
}
@media (max-width: 900px) {
  .lc-history-grid {
    grid-template-columns: 1fr;
  }
  .lc-history .lc-checkin-calendar {
    padding: 24px 0 0;
    border-left: 0;
    border-top: 1px solid var(--lc-line);
  }
  .lc-history .lc-month-grid,
  .lc-history .lc-month-week {
    max-width: 420px;
    margin-left: auto;
    margin-right: auto;
  }
  .lc-history .lc-month-day {
    max-height: 46px;
  }
  .lc-analysis-grid {
    gap: 22px;
  }
  .lc-subject-section {
    padding-left: 22px;
  }
}
@media (max-width: 600px) {
  .lc-analysis-grid {
    grid-template-columns: 1fr;
    gap: 24px;
  }
  .lc-subject-section {
    padding: 22px 0 0;
    border-left: 0;
    border-top: 1px solid var(--lc-line);
  }
  .lc-combined .lc-unified-results {
    grid-template-columns: 1fr 1fr;
    gap: 18px;
  }
  .lc-combined .lc-unified-results > div + div {
    padding-left: 16px;
  }
  .lc-combined .lc-unified-results > .lc-exam-result {
    grid-column: 1/-1;
    border-left: 0;
    border-top: 1px solid var(--lc-line);
    padding: 16px 0 0;
  }
  .lc-combined .lc-unified-results strong {
    font-size: 24px;
  }
}
/* Keep the lower dashboard cards compact without clipping their contents. */
.lc-grid {
  row-gap: 16px;
  align-items: start;
}
.lc-grid > .lc-card {
  padding: 16px 20px;
}
.lc-combined-head {
  margin-bottom: 15px;
}
.lc-combined-head h3 {
  margin-bottom: 5px;
}
.lc-combined .lc-unified-results {
  margin-bottom: 15px;
  padding-bottom: 15px;
  gap: 18px;
}
.lc-combined .lc-unified-results > div {
  gap: 7px;
}
.lc-combined .lc-unified-results strong {
  font-size: 25px;
}
.lc-combined .lc-unified-results .lc-scores strong {
  font-size: 16px;
}
.lc-combined .lc-section-title {
  margin-bottom: 10px;
}
.lc-combined .lc-subject-heading {
  margin-bottom: 12px;
}
.lc-combined .lc-source-list {
  gap: 13px;
  margin-top: 12px;
}
.lc-combined .lc-source > div:first-child {
  margin-bottom: 7px;
}
.lc-combined .lc-subject-chart {
  gap: 12px;
  max-height: 210px;
}
.lc-history .lc-chart {
  height: 160px;
  margin-top: 15px;
}
.lc-history .lc-bar-track {
  height: 130px;
}
.lc-history .lc-chart-foot {
  margin-top: 10px;
}
.lc-history .lc-checkin-calendar > p {
  margin-bottom: 10px;
}
.lc-history .lc-month-head {
  margin-bottom: 9px;
}
.lc-history .lc-month-week {
  margin-bottom: 5px;
}
.lc-history .lc-month-week,
.lc-history .lc-month-grid {
  gap: 2px;
}
.lc-history .lc-month-day {
  height: 29px;
  max-height: 29px;
  aspect-ratio: auto;
  border-radius: 7px;
}
.lc-history .lc-calendar-legend {
  margin-top: 10px;
}
.lc-records .lc-table-wrap {
  margin-top: 10px;
}
.lc-records th {
  padding: 9px;
}
.lc-records td {
  padding: 10px 9px;
}
.lc-ranking ol {
  margin-top: 12px;
}
.lc-ranking li {
  padding: 9px 0;
}
.lc-grid .lc-empty {
  padding: 22px 10px;
}
.lc-current,
.lc-start {
  padding: 13px 20px;
  margin-bottom: 16px;
}
@media (max-width: 900px) {
  .lc-history .lc-checkin-calendar {
    padding-top: 16px;
  }
}
@media (max-width: 600px) {
  .lc-grid > .lc-card {
    padding: 14px;
  }
  .lc-analysis-grid {
    gap: 16px;
  }
  .lc-subject-section {
    padding-top: 16px;
  }
  .lc-combined .lc-unified-results > .lc-exam-result {
    padding-top: 12px;
  }
  .lc-history .lc-month-day {
    height: 31px;
    max-height: 31px;
  }
}
</style>
