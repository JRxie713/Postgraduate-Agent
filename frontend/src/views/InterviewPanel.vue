<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import StudyTimer from '../features/learning/StudyTimer.vue'
import {
  abandonInterview,
  finishInterview,
  generateFollowUp,
  getCurrentQuestion,
  getInterviewConfig,
  getInterviewReport,
  getInterviewSession,
  heartbeatInterview,
  interviewReminders,
  interviewReportReminders,
  listEnglishReviews,
  listInterviewSessions,
  listInterviewTurns,
  reviewEnglishIntro,
  startInterview,
  submitInterviewAnswer
} from '../api/interview'

const props = defineProps({
  user: { type: Object, default: null }
})

const subTab = ref('train')
const message = ref('')
const busy = ref(false)

const majors = ['计算机', '软件工程', '电子信息', '数学', '经济学', '管理学', '其他']
const trainingTypes = [
  { value: 'comprehensive', label: '综合面试' },
  { value: 'professional', label: '专业面试' },
  { value: 'pressure', label: '压力面试' },
  { value: 'english', label: '英语面试' }
]
const difficulties = [
  { value: 'easy', label: '简单' },
  { value: 'medium', label: '中等' },
  { value: 'hard', label: '困难' }
]

const setup = ref({
  major: '计算机',
  trainingType: 'professional',
  difficulty: 'medium',
  pressureMode: false,
  background: ''
})

const session = ref(null)
const turn = ref(null)
const answer = ref('')
const report = ref(null)
// 报告已生成但尚未查看：先显示「查看报告」按钮，点击后才真正拉取（拉取才会标记已读）
const reportReady = ref(false)
const history = ref([])
const englishHistory = ref([])
const historyLoading = ref(false)

// 未读面试报告：Quartz 按 cron 扫描后写入 Redis，前端每 15 秒轮询一次结果
const unreadReports = ref([])
const unreadOpen = ref(false)
const dismissedUnreadIds = new Set()
let unreadTimer = null

const englishText = ref('')
const englishResult = ref(null)
// 批改结果已生成但尚未查看：先显示「查看批改结果」按钮
const englishResultVisible = ref(false)

// 超时未作答提醒（每 15 秒轮询一次，对应后端 Quartz 定时任务）
const reminders = ref([])
let reminderTimer = null

// ===== 单场面试倒计时：上限来自后端 interview.reminder.max-session-minutes =====
const maxSessionMinutes = ref(60)
const remainingSeconds = ref(0)
let countdownTimer = null
let countdownDeadline = 0

const countdownText = computed(() => {
  const total = Math.max(0, remainingSeconds.value)
  const m = Math.floor(total / 60)
  const s = total % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})
const countdownUrgent = computed(() => {
  const total = Math.max(1, Number(maxSessionMinutes.value) || 60) * 60
  const threshold = Math.min(300, Math.max(10, Math.round(total * 0.1)))
  return remainingSeconds.value > 0 && remainingSeconds.value <= threshold
})
const countdownExpired = computed(() => remainingSeconds.value <= 0)

function stopCountdown() {
  if (countdownTimer) {
    clearInterval(countdownTimer)
    countdownTimer = null
  }
}

// 以会话创建时间为起点计算剩余时长，换题、追问、继续作答都不会重置
function startCountdown() {
  stopCountdown()
  if (!session.value || session.value.status !== 'ongoing') return
  const limit = Math.max(1, Number(maxSessionMinutes.value) || 60)
  const startedAt = session.value.createTime ? new Date(session.value.createTime).getTime() : Date.now()
  const base = Number.isFinite(startedAt) ? startedAt : Date.now()
  countdownDeadline = base + limit * 60 * 1000
  remainingSeconds.value = Math.max(0, Math.ceil((countdownDeadline - Date.now()) / 1000))
  if (remainingSeconds.value <= 0) return
  countdownTimer = setInterval(() => {
    remainingSeconds.value = Math.max(0, Math.ceil((countdownDeadline - Date.now()) / 1000))
    if (remainingSeconds.value <= 0) stopCountdown()
  }, 1000)
}

async function loadInterviewConfig() {
  try {
    const data = await getInterviewConfig()
    if (data.code === 200 && data.data && data.data.maxSessionMinutes) {
      maxSessionMinutes.value = Number(data.data.maxSessionMinutes) || 60
      // 配置返回较晚时，按新上限重新计算剩余时间
      if (session.value && session.value.status === 'ongoing') startCountdown()
    }
  } catch {
    // 配置读取失败时保持默认 60 分钟，不阻塞答题
  }
}

// 进入会话 / 会话状态变化时自动开关倒计时
watch(
  () => (session.value ? `${session.value.id}|${session.value.status}|${session.value.createTime || ''}` : ''),
  () => {
    if (session.value && session.value.status === 'ongoing') {
      startCountdown()
    } else {
      stopCountdown()
    }
  }
)

async function pollReminders() {
  if (!props.user || props.user.id == null) return
  const data = await interviewReminders(props.user.id)
  if (data.code === 200) {
    reminders.value = data.data || []
  }
  await checkCurrentSession()
}

// 正在作答的会话若被后端自动放弃，立刻退回方向/难度选择页
async function checkCurrentSession() {
  if (!session.value || session.value.id == null) return
  if (session.value.status !== 'ongoing') return
  const detail = await getInterviewSession(session.value.id)
  if (detail.code !== 200 || !detail.data) return
  if (detail.data.status !== 'abandoned') {
    session.value = detail.data
    return
  }
  const abandonedId = session.value.id
  reminders.value = reminders.value.filter((item) => item.sessionId !== abandonedId)
  resetInterview()
  subTab.value = 'train'
  message.value = '该场面试已自动放弃（长时间未作答或超过单场最长时长），请重新选择方向与难度'
  await loadHistory()
}

onMounted(() => {
  loadInterviewConfig()
  pollUnreadReports()
  unreadTimer = setInterval(pollUnreadReports, 15000)
  pollReminders()
  reminderTimer = setInterval(pollReminders, 15000)
})

onUnmounted(() => {
  stopCountdown()
  if (reminderTimer) clearInterval(reminderTimer)
  if (unreadTimer) clearInterval(unreadTimer)
})

async function resumeReminder(item) {
  // 先刷新后端活跃时间，让"闲置分钟数"从 0 重新计算
  await heartbeatInterview(item.sessionId)
  reminders.value = reminders.value.filter((row) => row.sessionId !== item.sessionId)
  // 已经停留在这一场面试：只刷新计时，不重新加载，避免清空正在输入的草稿
  const alreadyHere = session.value && session.value.id === item.sessionId && turn.value
  if (!alreadyHere) {
    await openHistory({ id: item.sessionId, status: 'ongoing' })
  }
  await pollReminders()
}

// 放弃进行中的面试
async function giveUp(sessionId) {
  if (!window.confirm('确定放弃这场面试吗？放弃后不会再提醒，也不会生成报告')) return
  const data = await abandonInterview(sessionId)
  if (data.code !== 200) {
    message.value = data.message || '放弃失败'
    return
  }
  message.value = '已放弃该场面试'
  reminders.value = reminders.value.filter((item) => item.sessionId !== sessionId)
  if (session.value && session.value.id === sessionId) {
    session.value = null
    turn.value = null
    subTab.value = 'train'
  }
  await loadHistory()
  await pollReminders()
}

const typeText = (value) => {
  const hit = trainingTypes.find((item) => item.value === value)
  return hit ? hit.label : value || '—'
}
const difficultyText = (value) => {
  const hit = difficulties.find((item) => item.value === value)
  return hit ? hit.label : value || '—'
}
const statusText = (value) => ({ ongoing: '进行中', finished: '已结束', abandoned: '已放弃' }[value] || value || '—')
const scoreOf = (value) => (value == null ? '—' : Math.round(value * 10) / 10)
const answered = computed(() => !!turn.value && !!turn.value.studentAnswer)

// 超时提醒只在"正在作答且还没动笔"时显示：查看历史评分、报告页、已开始输入都不打扰
const showReminders = computed(
  () =>
    reminders.value.length > 0 &&
    subTab.value === 'train' &&
    !!session.value &&
    session.value.status === 'ongoing' &&
    !!turn.value &&
    !answered.value &&
    !answer.value.trim()
)

// 输入框被清空时重新计时：先撤下提醒并刷新后端活跃时间，等再次闲置到设定时长才会重新提醒
async function restartIdleCountdown() {
  if (!session.value || session.value.status !== 'ongoing') return
  reminders.value = reminders.value.filter((row) => row.sessionId !== session.value.id)
  await heartbeatInterview(session.value.id)
}

// 打字过程中节流刷新活跃时间，避免"写了很久"被判成超时未作答
let typingAt = 0
async function touchTyping() {
  if (!session.value || session.value.status !== 'ongoing') return
  const now = Date.now()
  if (now - typingAt < 20000) return
  typingAt = now
  await heartbeatInterview(session.value.id)
}

watch(answer, (val, old) => {
  if (!session.value || session.value.status !== 'ongoing' || !turn.value || answered.value) return
  if (!val.trim()) {
    // 只有"原本有字 → 被清空"才重新计时；下一题等程序化重置不触发
    if (old && old.trim()) restartIdleCountdown()
    return
  }
  touchTyping()
})

// 单题综合分（与报告同权重换算到 100 分制）
function totalOf(t) {
  if (!t || t.aiExpression == null) return null
  const weighted =
    (t.aiExpression * 0.2 + t.aiProfessional * 0.3 + t.aiLogic * 0.2 + t.aiAdaptability * 0.15) / 0.85
  return Math.round(weighted * 10) / 10
}

function scoresOf(t) {
  if (!t) return []
  return [
    { label: '表达', value: t.aiExpression },
    { label: '专业', value: t.aiProfessional },
    { label: '逻辑', value: t.aiLogic },
    { label: '应变', value: t.aiAdaptability }
  ]
}

const turnTotal = computed(() => totalOf(turn.value))
const turnScores = computed(() => scoresOf(turn.value))

// 回看上一题：只读浏览已作答轮次，不调用 heartbeat，不会重置超时提醒的计时
const answeredTurns = ref([])
const reviewIndex = ref(null)
const reviewTurn = computed(() =>
  reviewIndex.value == null ? null : answeredTurns.value[reviewIndex.value] || null
)
const canPrevious = computed(() => {
  if (!session.value || session.value.status !== 'ongoing' || !turn.value) return false
  return turn.value.roundIndex > 1
})

async function openReview() {
  if (!session.value) return
  const data = await listInterviewTurns(session.value.id)
  if (data.code !== 200) {
    message.value = data.message || '加载历史作答失败'
    return
  }
  const currentRound = turn.value ? turn.value.roundIndex : Number.MAX_SAFE_INTEGER
  answeredTurns.value = (data.data || []).filter(
    (item) => item.studentAnswer && item.roundIndex < currentRound
  )
  if (!answeredTurns.value.length) {
    message.value = '还没有可回看的上一题'
    return
  }
  message.value = ''
  reviewIndex.value = answeredTurns.value.length - 1
}

function stepReview(step) {
  const base = reviewIndex.value == null ? 0 : reviewIndex.value
  const next = base + step
  if (next >= 0 && next < answeredTurns.value.length) reviewIndex.value = next
}

function exitReview() {
  reviewIndex.value = null
}

const scoreRows = computed(() => {
  if (!report.value || !report.value.score) return []
  const s = report.value.score
  return [
    { label: '表达能力', value: s.expression },
    { label: '专业知识', value: s.professional },
    { label: '逻辑思维', value: s.logic },
    { label: '英语能力', value: s.english },
    { label: '应变能力', value: s.adaptability }
  ]
})

async function beginInterview() {
  if (!props.user || props.user.id == null) {
    message.value = '登录状态已失效，请重新登录'
    return
  }
  busy.value = true
  message.value = ''
  try {
    const data = await startInterview({
      userId: props.user.id,
      major: setup.value.major,
      trainingType: setup.value.trainingType,
      difficulty: setup.value.difficulty,
      pressureMode: setup.value.pressureMode,
      background: setup.value.background ? setup.value.background.trim() : null
    })
    if (data.code === 200) {
      session.value = data.data
      report.value = null
      reportReady.value = false
      turn.value = null
      answer.value = ''
      await loadQuestion()
    } else {
      message.value = data.message || '开始面试失败'
    }
  } finally {
    busy.value = false
  }
}

async function loadQuestion() {
  if (!session.value) return
  reviewIndex.value = null
  answeredTurns.value = []
  const data = await getCurrentQuestion(session.value.id)
  if (data.code === 200) {
    turn.value = data.data
    answer.value = ''
  } else {
    message.value = data.message || '获取题目失败'
  }
}

async function submitAnswer() {
  if (!session.value || !turn.value) return
  if (!answer.value.trim()) {
    message.value = '请先填写你的回答'
    return
  }
  busy.value = true
  message.value = ''
  try {
    const data = await submitInterviewAnswer(session.value.id, {
      sessionId: session.value.id,
      roundIndex: turn.value.roundIndex,
      answer: answer.value.trim()
    })
    if (data.code === 200) {
      turn.value = data.data
      session.value.currentRound = data.data.roundIndex
    } else {
      message.value = data.message || '提交回答失败'
    }
  } finally {
    busy.value = false
  }
}

async function askFollowUp() {
  if (!session.value || !turn.value) return
  busy.value = true
  message.value = ''
  try {
    const data = await generateFollowUp(session.value.id, turn.value.roundIndex)
    if (data.code === 200) {
      turn.value = data.data
      answer.value = ''
      session.value.totalRounds = (session.value.totalRounds || 0) + 1
      message.value = '面试官抛出了一个新的追问，请继续作答'
    } else {
      message.value = data.message || '生成追问失败'
    }
  } finally {
    busy.value = false
  }
}

async function nextQuestion() {
  busy.value = true
  message.value = ''
  try {
    await loadQuestion()
  } finally {
    busy.value = false
  }
}

async function endInterview() {
  if (!session.value) return
  busy.value = true
  message.value = ''
  try {
    const data = await finishInterview(session.value.id)
    if (data.code === 200) {
      session.value.status = 'finished'
      // 只生成报告，不自动打开：避免没来得及验证「未读报告提醒」就被标记已读
      report.value = null
      reportReady.value = true
      message.value = '面试已结束，报告已生成。点击「查看报告」阅读'
    } else {
      message.value = data.message || '生成报告失败'
    }
  } finally {
    busy.value = false
  }
}

// 用户主动点击「查看报告」才拉取，GET /report 会把 report_read 置 1
async function viewReport() {
  if (!session.value) return
  reportReady.value = false
  await loadReport(session.value.id)
  if (!report.value) reportReady.value = true
}

async function loadReport(id) {
  const data = await getInterviewReport(id)
  if (data.code === 200) {
    report.value = data.data
  } else {
    message.value = data.message || '加载报告失败'
  }
}

function resetInterview() {
  session.value = null
  turn.value = null
  report.value = null
  reportReady.value = false
  answer.value = ''
  message.value = ''
  reviewIndex.value = null
  answeredTurns.value = []
}

async function loadHistory() {
  if (!props.user || props.user.id == null) return
  historyLoading.value = true
  try {
    const [sessions, reviews] = await Promise.all([
      listInterviewSessions(props.user.id),
      listEnglishReviews(props.user.id)
    ])
    history.value = sessions.code === 200 ? sessions.data || [] : []
    englishHistory.value = reviews.code === 200 ? reviews.data || [] : []
    if (sessions.code !== 200) message.value = sessions.message || '加载历史记录失败'
  } finally {
    historyLoading.value = false
  }
}

// 轮询 Quartz 扫描结果：只展示尚未被用户"稍后"掉的未读报告
async function pollUnreadReports() {
  if (!props.user || props.user.id == null) return
  try {
    const data = await interviewReportReminders(props.user.id)
    if (data.code !== 200) return
    const list = (data.data || []).filter((item) => !dismissedUnreadIds.has(item.id))
    if (!list.length) {
      unreadReports.value = []
      unreadOpen.value = false
      return
    }
    unreadReports.value = list
    unreadOpen.value = true
  } catch {
    // 提醒失败不影响面试主流程
  }
}

function closeUnread() {
  unreadReports.value.forEach((item) => dismissedUnreadIds.add(item.id))
  unreadOpen.value = false
}

function goUnread() {
  closeUnread()
  switchSub('history')
}

// 点开一条自我介绍批改记录：回到批改页展示当时的评分与建议
function openEnglishHistory(item) {
  englishResult.value = item
  englishResultVisible.value = true
  englishText.value = item.introduction || ''
  subTab.value = 'english'
  message.value = ''
}

async function openHistory(item) {
  busy.value = true
  message.value = ''
  try {
    const detail = await getInterviewSession(item.id)
    if (detail.code !== 200) {
      message.value = detail.message || '加载会话失败'
      return
    }
    session.value = detail.data
    report.value = null
    reportReady.value = false
    turn.value = null
    subTab.value = 'train'
    if (item.status === 'finished') {
      await loadReport(item.id)
    } else if (item.status === 'ongoing') {
      await loadQuestion()
    }
  } finally {
    busy.value = false
  }
}

async function submitEnglish() {
  if (!englishText.value.trim()) {
    message.value = '请先输入自我介绍'
    return
  }
  busy.value = true
  message.value = ''
  try {
    const data = await reviewEnglishIntro(
      englishText.value.trim(),
      props.user && props.user.id != null ? props.user.id : null
    )
    if (data.code === 200) {
      englishResult.value = data.data
      // 批改完成先不展示结果，等用户点「查看批改结果」
      englishResultVisible.value = false
      message.value = '批改已完成，点击「查看批改结果」查看'
    } else {
      message.value = data.message || '批改失败'
    }
  } finally {
    busy.value = false
  }
}

function switchSub(name) {
  subTab.value = name
  message.value = ''
  if (name === 'history') loadHistory()
}
</script>

<template>
  <section class="interview">
    <StudyTimer
      v-if="session && subTab === 'train'"
      :key="session.id"
      source="INTERVIEW"
      :business-id="session.id"
      :subject="session.major || '复试训练'"
      :enabled="session.status === 'ongoing'"
      :stop="session.status !== 'ongoing'"
      automatic
    />
    <div class="panel-head">
      <h2>复试 AI 训练</h2>
    </div>

    <div class="chips">
      <button :class="['chip', { active: subTab === 'train' }]" type="button" @click="switchSub('train')">模拟面试</button>
      <button :class="['chip', { active: subTab === 'history' }]" type="button" @click="switchSub('history')">历史记录</button>
      <button :class="['chip', { active: subTab === 'english' }]" type="button" @click="switchSub('english')">自我介绍批改</button>
    </div>

    <p v-if="message" class="message">{{ message }}</p>

    <!-- 超时未作答提醒（后端 Quartz 任务扫描结果） -->
    <div v-if="showReminders" class="reminder">
      <p v-for="item in reminders" :key="item.sessionId" class="reminder-row">
        <span class="reminder-text">{{ item.message }}</span>
        <button class="reminder-btn" type="button" @click="resumeReminder(item)">继续作答</button>
        <button class="reminder-btn ghost" type="button" @click="giveUp(item.sessionId)">放弃</button>
      </p>
    </div>

    <!-- 未读面试报告弹窗：前端根据会话列表判断，不依赖定时任务 -->
    <div v-if="unreadOpen && unreadReports.length" class="unread-mask" @click.self="closeUnread">
      <div class="unread-dialog" role="dialog" aria-modal="true">
        <h3>你有 {{ unreadReports.length }} 份面试报告未读</h3>
        <p class="unread-sub">后台定时任务扫描到你有未读报告。</p>
        <ul class="unread-list">
          <li v-for="item in unreadReports" :key="item.id">
            <span>{{ item.major }} · {{ typeText(item.trainingType) }}</span>
            <em>{{ String(item.createTime || '').replace('T', ' ').slice(0, 16) }}</em>
          </li>
        </ul>
        <div class="unread-actions">
          <button class="ghost" type="button" @click="closeUnread">稍后</button>
          <button class="primary" type="button" @click="goUnread">去查看</button>
        </div>
      </div>
    </div>

    <!-- ===== 模拟面试 ===== -->
    <template v-if="subTab === 'train'">
      <!-- 未开始：配置 -->
      <div v-if="!session" class="card setup">
        <div class="setup-grid">
          <label>
            <span>目标专业</span>
            <select v-model="setup.major">
              <option v-for="m in majors" :key="m" :value="m">{{ m }}</option>
            </select>
          </label>
          <label>
            <span>训练类型</span>
            <select v-model="setup.trainingType">
              <option v-for="t in trainingTypes" :key="t.value" :value="t.value">{{ t.label }}</option>
            </select>
          </label>
          <label>
            <span>难度</span>
            <select v-model="setup.difficulty">
              <option v-for="d in difficulties" :key="d.value" :value="d.value">{{ d.label }}</option>
            </select>
          </label>
          <label class="check">
            <input v-model="setup.pressureMode" type="checkbox" />
            <span>开启压力追问</span>
          </label>
        </div>
        <label class="background-field">
          <span>报考方向 / 简历要点（可选，配置 AI 后用于生成更有针对性的题目）</span>
          <textarea
            v-model="setup.background"
            rows="2"
            maxlength="500"
            placeholder="例如：报考计算机学硕，做过基于 Spring Boot 的考研平台，熟悉 Redis 与 Kafka"
          ></textarea>
        </label>
        <button class="primary" type="button" :disabled="busy" @click="beginInterview">
          {{ busy ? '准备中…' : '开始模拟面试' }}
        </button>
      </div>

      <!-- 进行中 -->
      <div v-else-if="session.status === 'ongoing'" class="card">
        <div class="session-bar">
          <span class="tag">{{ session.major }}</span>
          <span class="tag">{{ typeText(session.trainingType) }}</span>
          <span class="tag">{{ difficultyText(session.difficulty) }}</span>
          <span v-if="session.pressureMode" class="tag danger">压力模式</span>
          <span class="rounds">第 {{ turn ? turn.roundIndex : session.currentRound }} / {{ session.totalRounds }} 轮</span>
          <button
            v-if="canPrevious && !reviewTurn"
            class="ghost sm"
            type="button"
            @click="openReview"
          >
            上一题
          </button>
        </div>

        <!-- 回看上一题：只读浏览，不调用 heartbeat，不会重置超时提醒的计时 -->
        <div v-if="reviewTurn" class="review-panel">
          <div class="review-head">
            <span class="review-title">回看第 {{ reviewTurn.roundIndex }} 轮</span>
            <div class="review-nav">
              <button class="ghost sm" type="button" :disabled="reviewIndex <= 0" @click="stepReview(-1)">
                再上一题
              </button>
              <button
                class="ghost sm"
                type="button"
                :disabled="reviewIndex >= answeredTurns.length - 1"
                @click="stepReview(1)"
              >
                下一题
              </button>
              <button class="ghost sm" type="button" @click="exitReview">返回当前题目</button>
            </div>
          </div>
          <p class="review-q">{{ reviewTurn.question }}</p>
          <p class="fb-answer">{{ reviewTurn.studentAnswer }}</p>
          <p v-if="totalOf(reviewTurn) != null" class="fb-total">
            本题综合评分 <strong>{{ totalOf(reviewTurn) }}</strong> <span>/ 100</span>
          </p>
          <div class="scores">
            <div v-for="s in scoresOf(reviewTurn)" :key="s.label" class="score-item">
              <span>{{ s.label }}</span>
              <strong>{{ scoreOf(s.value) }}</strong>
              <em>/100</em>
            </div>
          </div>
          <p class="fb-text">{{ reviewTurn.aiFeedback }}</p>
        </div>

        <template v-else>
        <div v-if="turn" class="question">
          <p class="q-label">
            面试官提问
            <span v-if="turn.isFollowup" class="badge">追问</span>
            <span v-else-if="!turn.questionId" class="badge ai">AI 出题</span>
          </p>
          <p class="q-text">{{ turn.question }}</p>
        </div>

        <p
          v-if="turn && !answered"
          :class="['countdown-hint', { urgent: countdownUrgent, expired: countdownExpired }]"
        >
          单场面试最长 {{ maxSessionMinutes }} 分钟 · 剩余
          <strong>{{ countdownText }}</strong>
          <span v-if="countdownExpired">，已超过单场最长时长，请尽快结束并生成报告</span>
        </p>

        <textarea
          v-if="turn && !answered"
          v-model="answer"
          class="answer"
          rows="6"
          placeholder="请组织语言作答：先给结论，再分点展开，最后总结"
        ></textarea>

        <div v-if="turn && answered" class="feedback">
          <div class="fb-head">
            <span>你的回答</span>
            <span :class="['badge', turn.ruleBased ? 'warn' : 'ok']">
              {{ turn.ruleBased ? '规则化点评' : '大模型点评' }}
            </span>
          </div>
          <p class="fb-answer">{{ turn.studentAnswer }}</p>
          <p v-if="turnTotal != null" class="fb-total">
            本题综合评分 <strong>{{ turnTotal }}</strong> <span>/ 100</span>
            <em>（下方四项为分维度得分，满分均为 100）</em>
          </p>
          <div class="scores">
            <div v-for="s in turnScores" :key="s.label" class="score-item">
              <span>{{ s.label }}</span>
              <strong>{{ scoreOf(s.value) }}</strong>
              <em>/100</em>
            </div>
          </div>
          <p class="fb-text">{{ turn.aiFeedback }}</p>
        </div>

        <div class="actions">
          <template v-if="turn && !answered">
            <button class="primary" type="button" :disabled="busy" @click="submitAnswer">
              {{ busy ? '评分中…' : '提交回答' }}
            </button>
          </template>
          <template v-else-if="turn">
            <button class="ghost" type="button" :disabled="busy" @click="nextQuestion">下一题</button>
            <button class="ghost" type="button" :disabled="busy" @click="askFollowUp">让面试官追问</button>
            <button class="primary" type="button" :disabled="busy" @click="endInterview">结束并生成报告</button>
          </template>
        </div>
        </template>
      </div>

      <!-- 已放弃：不生成报告，提示重新开一场 -->
      <div v-else-if="session.status === 'abandoned'" class="card">
        <h3>该场面试已放弃</h3>
        <p class="summary">这场面试没有生成报告，请重新开一场。</p>
        <button class="primary" type="button" @click="resetInterview">重新开一场</button>
      </div>

      <!-- 已结束：报告 -->
      <div v-else class="card">
        <div v-if="report" class="report">
          <div class="report-head">
            <div>
              <h3>面试报告</h3>
              <p class="report-sub">
                {{ session.major }} · {{ typeText(session.trainingType) }} · {{ difficultyText(session.difficulty) }}
                <span :class="['badge', report.ruleBased ? 'warn' : 'ok']">
                  {{ report.ruleBased ? '规则化兜底' : '大模型生成' }}
                </span>
              </p>
            </div>
            <div class="total">
              <strong>{{ scoreOf(report.totalScore) }}<em>分</em></strong>
              <span>总分 · 满分 100</span>
            </div>
          </div>

          <div class="dims">
            <div v-for="row in scoreRows" :key="row.label" class="dim">
              <span class="dim-label">{{ row.label }}</span>
              <div class="bar"><div class="bar-in" :style="{ width: (row.value || 0) + '%' }"></div></div>
              <span class="dim-value">{{ scoreOf(row.value) }} / 100</span>
            </div>
          </div>

          <p class="summary">{{ report.summary }}</p>

          <div class="report-cols">
            <div>
              <h4>主要问题</h4>
              <ul><li v-for="(item, i) in report.mainIssues || []" :key="'i' + i">{{ item }}</li></ul>
            </div>
            <div>
              <h4>改进建议</h4>
              <ul><li v-for="(item, i) in report.suggestions || []" :key="'s' + i">{{ item }}</li></ul>
            </div>
          </div>
        </div>
        <div v-else-if="reportReady">
          <h3>面试报告已生成</h3>
          <button class="primary" type="button" @click="viewReport">查看报告</button>
        </div>
        <p v-else class="empty">报告生成中…</p>

        <button class="primary" type="button" @click="resetInterview">再来一场</button>
      </div>
    </template>

    <!-- ===== 历史记录：模拟面试 + 自我介绍批改 ===== -->
    <template v-else-if="subTab === 'history'">
      <p v-if="historyLoading" class="empty">加载中…</p>
      <template v-else>
        <div class="history-block">
          <h4 class="history-title">模拟面试</h4>
          <p v-if="!history.length" class="empty">还没有面试记录，先去「模拟面试」开一场吧</p>
          <div v-else class="history">
            <div v-for="item in history" :key="item.id" class="history-row">
              <button class="h-open" type="button" @click="openHistory(item)">
                <span class="h-main">
                  {{ item.major }} · {{ typeText(item.trainingType) }}
                  <em v-if="item.status === 'finished' && item.reportRead === 0" class="h-unread">报告未读</em>
                </span>
                <span class="h-meta">{{ difficultyText(item.difficulty) }} · {{ statusText(item.status) }}</span>
                <span class="h-score">{{ item.score == null ? '—' : scoreOf(item.score) + ' 分' }}</span>
                <span class="h-time">{{ String(item.createTime || '').replace('T', ' ').slice(0, 16) }}</span>
              </button>
              <button
                v-if="item.status === 'ongoing'"
                class="h-abandon"
                type="button"
                @click="giveUp(item.id)"
              >
                放弃
              </button>
            </div>
          </div>
        </div>

        <div class="history-block">
          <h4 class="history-title">自我介绍批改</h4>
          <p v-if="!englishHistory.length" class="empty">还没有批改记录，去「自我介绍批改」提交一段试试</p>
          <div v-else class="history">
            <div v-for="item in englishHistory" :key="'e' + item.id" class="history-row">
              <button class="h-open" type="button" @click="openEnglishHistory(item)">
                <span class="h-main">{{ item.language === 'zh' ? '中文自我介绍' : '英文自我介绍' }}</span>
                <span class="h-meta">{{ item.ruleBased ? '规则化点评' : '大模型点评' }}</span>
                <span class="h-score">{{ scoreOf(item.totalScore) }} 分</span>
                <span class="h-time">{{ String(item.createTime || '').replace('T', ' ').slice(0, 16) }}</span>
              </button>
            </div>
          </div>
        </div>
      </template>
    </template>

    <!-- ===== 自我介绍批改（中英文自适应） ===== -->
    <template v-else>
      <div class="card">
        <label class="block-label">自我介绍（中文约 200-300 字 / 英文约 120-150 词效果最佳，中英文均可）</label>
        <textarea
          v-model="englishText"
          class="answer"
          rows="8"
          placeholder="支持中文或英文，例如：各位老师好，我是…… / Good morning professors. I am ..."
        ></textarea>
        <div class="actions">
          <button class="primary" type="button" :disabled="busy" @click="submitEnglish">
            {{ busy ? '批改中…' : '提交批改' }}
          </button>
        </div>
      </div>

      <div v-if="englishResult && !englishResultVisible" class="card">
        <h3>批改已完成</h3>
        <p class="summary">批改结果已生成，点击下方按钮查看。</p>
        <button class="primary" type="button" @click="englishResultVisible = true">查看批改结果</button>
      </div>

      <div v-if="englishResult && englishResultVisible" class="card">
        <div class="report-head">
          <div>
            <h3>批改结果</h3>
            <p class="report-sub">
              <span :class="['badge', englishResult.ruleBased ? 'warn' : 'ok']">
                {{ englishResult.ruleBased ? '规则化兜底' : '大模型点评' }}
              </span>
            </p>
          </div>
          <div class="total">
            <strong>{{ scoreOf(englishResult.totalScore) }}<em>分</em></strong>
            <span>总分 · 满分 100</span>
          </div>
        </div>

        <div class="dims">
          <div class="dim">
            <span class="dim-label">语言表达</span>
            <div class="bar"><div class="bar-in" :style="{ width: (englishResult.vocabularyScore || 0) + '%' }"></div></div>
            <span class="dim-value">{{ scoreOf(englishResult.vocabularyScore) }} / 100</span>
          </div>
          <div class="dim">
            <span class="dim-label">语法规范</span>
            <div class="bar"><div class="bar-in" :style="{ width: (englishResult.grammarScore || 0) + '%' }"></div></div>
            <span class="dim-value">{{ scoreOf(englishResult.grammarScore) }} / 100</span>
          </div>
          <div class="dim">
            <span class="dim-label">结构清晰度</span>
            <div class="bar"><div class="bar-in" :style="{ width: (englishResult.structureScore || 0) + '%' }"></div></div>
            <span class="dim-value">{{ scoreOf(englishResult.structureScore) }} / 100</span>
          </div>
        </div>

        <p class="summary">{{ englishResult.overallComment }}</p>

        <div class="report-cols">
          <div>
            <h4>表达问题</h4>
            <ul>
              <li v-for="(item, i) in englishResult.grammarMistakes || []" :key="'g' + i">{{ item }}</li>
              <li v-if="!(englishResult.grammarMistakes || []).length" class="muted">未发现明显问题</li>
            </ul>
          </div>
          <div>
            <h4>改进建议</h4>
            <ul><li v-for="(item, i) in englishResult.suggestions || []" :key="'es' + i">{{ item }}</li></ul>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.interview { display: grid; gap: 14px; font-size: var(--text-base); }
.panel-head { display: flex; align-items: baseline; justify-content: space-between; }
.panel-head h2 { margin: 0; font-size: var(--text-xl); font-weight: 650; letter-spacing: -0.2px; color: var(--color-text); }
.hint { font-size: 12px; color: var(--color-text-muted); }
.chips { display: flex; gap: 8px; flex-wrap: wrap; }
.chip {
  padding: 6px 14px; border: 1px solid var(--color-line-strong); border-radius: 999px;
  background: #ffffff; color: var(--color-text-body); font-size: var(--text-sm); cursor: pointer;
}
.chip.active { border-color: var(--color-primary); background: var(--brand-50); color: var(--brand-700); }
.message {
  margin: 0; padding: 10px 12px; border-radius: 9px; background: #ffffff;
  border: 1px solid var(--color-line); font-size: var(--text-base); color: var(--color-text-body);
}
.card { padding: 18px; background: #ffffff; border: 1px solid var(--color-line); border-radius: 14px; }
.reminder {
  display: grid; gap: 8px; padding: 12px 14px; border-radius: 12px;
  background: #fffaeb; border: 1px solid #fec84b;
}
.reminder-row { margin: 0; display: flex; align-items: center; gap: 12px; }
.reminder-text { font-size: var(--text-base); color: #b54708; line-height: 1.6; }
.reminder-btn {
  margin-left: auto; flex: none; padding: 6px 14px; border: none; border-radius: 8px;
  background: #dc6803; color: #fff; font-size: 12px; cursor: pointer;
}
.reminder-btn:hover { background: #b54708; }
.reminder-btn.ghost { background: #fff; color: #b54708; border: 1px solid #fec84b; }
.unread-mask {
  position: fixed; inset: 0; z-index: 80; display: flex; align-items: center; justify-content: center;
  background: rgba(15, 23, 42, 0.38); padding: 20px;
}
.unread-dialog {
  width: min(520px, 100%); background: #fff; border-radius: 16px; padding: 22px 24px;
  border: 1px solid var(--color-line); box-shadow: 0 24px 60px rgba(16, 24, 40, 0.22);
}
.unread-dialog h3 { margin: 0 0 6px; font-size: var(--text-lg); color: var(--color-text); }
.unread-sub { margin: 0 0 14px; font-size: var(--text-sm); color: var(--color-text-muted); }
.unread-list { margin: 0 0 18px; padding: 0; list-style: none; display: grid; gap: 8px; max-height: 220px; overflow: auto; }
.unread-list li {
  display: flex; justify-content: space-between; gap: 12px; padding: 10px 12px;
  background: var(--color-surface-sub); border-radius: 10px; font-size: var(--text-base); color: var(--color-text);
}
.unread-list em { font-style: normal; font-size: var(--text-xs); color: var(--color-text-muted); flex: none; }
.unread-actions { display: flex; justify-content: flex-end; gap: 10px; }
.unread-actions .primary { margin-top: 0; }
.unread-actions .ghost { padding: 8px 16px; }
.setup-grid { display: flex; flex-wrap: wrap; gap: 14px; align-items: flex-end; }
.setup-grid label { display: grid; gap: 6px; font-size: 12px; color: #6b7688; }
.setup-grid label.check { display: flex; align-items: center; gap: 8px; font-size: 13px; color: var(--color-text-body); }
.setup-grid select {
  padding: 8px 10px; border: 1px solid var(--color-line-strong); border-radius: 8px;
  font-size: var(--text-base); color: var(--color-text); background: #fff;
}
.primary {
  margin-top: 16px; padding: 9px 18px; border: none; border-radius: 8px;
  background: var(--color-primary); color: #fff; font-size: 13px; cursor: pointer;
}
.primary:disabled { opacity: 0.6; cursor: not-allowed; }
.ghost {
  padding: 9px 16px; border: 1px solid var(--color-line-strong); border-radius: 8px;
  background: #fff; color: var(--brand-700); font-size: 13px; cursor: pointer;
}
.ghost.sm { padding: 5px 10px; font-size: 12px; }
.review-panel {
  padding: 14px 16px; border: 1px solid #dbe6fb; border-radius: 12px; background: #f7faff;
}
.review-head { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 10px; }
.review-title { font-size: 12px; color: var(--brand-700); }
.review-nav { margin-left: auto; display: flex; gap: 8px; flex-wrap: wrap; }
.review-q { margin: 0 0 10px; font-size: var(--text-base); line-height: 1.7; color: var(--color-text); }
.session-bar { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-bottom: 14px; }
.tag { padding: 2px 10px; border-radius: 999px; background: var(--brand-50); color: var(--brand-700); font-size: 12px; }
.tag.danger { background: #fef3f2; color: #b42318; }
.rounds { margin-left: auto; font-size: 12px; color: var(--color-text-muted); }
.question { padding: 14px 16px; background: var(--color-surface-sub); border-radius: 12px; }
.q-label { margin: 0 0 8px; font-size: 12px; color: var(--color-text-muted); }
.q-text { margin: 0; font-size: var(--text-lg); line-height: 1.7; color: var(--color-text); }
.badge { margin-left: 8px; padding: 1px 8px; border-radius: 999px; font-size: 11px; }
.badge.ok { background: #ecfdf3; color: #067647; }
.badge.warn { background: #fffaeb; color: #b54708; }
.badge.ai { background: var(--brand-50); color: #2a5bd7; }
.background-field { display: block; margin-top: 12px; }
.background-field span { display: block; margin-bottom: 6px; font-size: 12px; color: var(--color-text-muted); }
.background-field textarea {
  width: 100%; box-sizing: border-box; padding: 10px 12px;
  border: 1px solid var(--color-line-strong); border-radius: 10px;
  font-size: var(--text-base); line-height: 1.6; resize: vertical;
}
.answer {
  width: 100%; margin-top: 14px; padding: 12px 14px; box-sizing: border-box;
  border: 1px solid var(--color-line-strong); border-radius: 10px; font-size: var(--text-base); line-height: 1.7;
  color: var(--color-text); resize: vertical; font-family: inherit;
}
.feedback { margin-top: 14px; padding: 14px 16px; border: 1px solid var(--color-surface-sub); border-radius: 12px; }
.fb-head { display: flex; justify-content: space-between; font-size: 12px; color: var(--color-text-muted); }
.fb-answer { margin: 8px 0 12px; font-size: var(--text-base); color: var(--color-text-body); line-height: 1.7; white-space: pre-wrap; }
.scores { display: flex; gap: 10px; flex-wrap: wrap; }
.fb-total { margin: 0 0 10px; font-size: var(--text-base); color: var(--color-text-body); }
.fb-total strong { font-size: 18px; color: var(--color-primary); }
.fb-total em { font-style: normal; font-size: 11px; color: #8a94a6; margin-left: 4px; }
.score-item {
  display: flex; flex-direction: column; align-items: center; gap: 2px;
  padding: 8px 16px; border-radius: 10px; background: var(--brand-50);
}
.score-item span { font-size: 11px; color: #5a6b85; }
.score-item strong { font-size: 16px; color: var(--color-primary); }
.score-item em { font-style: normal; font-size: 10px; color: #8a94a6; }
.fb-text { margin: 12px 0 0; font-size: var(--text-base); line-height: 1.8; color: var(--color-text); white-space: pre-wrap; }
.actions { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 16px; }
.report-head { display: flex; justify-content: space-between; align-items: flex-start; }
.report-head h3 { margin: 0 0 6px; font-size: 16px; color: var(--color-text); }
.report-sub { margin: 0; font-size: 12px; color: var(--color-text-muted); }
.total { text-align: right; }
.total strong { display: block; font-size: 30px; color: var(--color-primary); line-height: 1; }
.total strong em { font-style: normal; font-size: 14px; margin-left: 3px; }
.total span { font-size: 12px; color: var(--color-text-muted); }
.dims { display: grid; gap: 10px; margin: 18px 0; }
.dim { display: grid; grid-template-columns: 70px 1fr 74px; align-items: center; gap: 12px; }
.dim-label { font-size: 12px; color: #5a6b85; }
.bar { height: 8px; background: var(--color-surface-sub); border-radius: 999px; overflow: hidden; }
.bar-in { height: 100%; background: linear-gradient(90deg, var(--color-primary), var(--color-primary)); }
.dim-value { font-size: 13px; color: var(--color-primary); text-align: right; }
.summary {
  margin: 0 0 16px; padding: 14px 16px; border-radius: 12px;
  background: var(--color-surface-sub); font-size: var(--text-base); line-height: 1.8; color: var(--color-text);
}
.report-cols { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.report-cols h4 { margin: 0 0 8px; font-size: var(--text-base); color: var(--color-text); }
.report-cols ul { margin: 0; padding-left: 18px; display: grid; gap: 6px; }
.report-cols li { font-size: var(--text-base); line-height: 1.7; color: var(--color-text-body); word-break: break-word; }
.muted { color: var(--color-text-faint); }
.countdown-hint { margin: 0 0 8px; font-size: 12px; color: #5a6b85; }
.countdown-hint strong { margin-left: 4px; color: var(--color-primary); font-size: 14px; }
.countdown-hint.urgent strong { color: #d97706; }
.countdown-hint.expired { color: #d92d20; }
.countdown-hint.expired strong { color: #d92d20; }
.history-block { display: grid; gap: 10px; }
.history-title { margin: 0; font-size: 14px; color: var(--color-text); }
.history { display: grid; gap: 10px; }
.history-row {
  display: grid; grid-template-columns: 1fr auto; align-items: center; gap: 8px;
  padding: 6px 10px 6px 6px; background: #fff; border: 1px solid var(--color-line); border-radius: 12px;
}
.history-row:hover { border-color: var(--color-primary); }
.h-open {
  display: grid; grid-template-columns: 1.6fr 1.4fr 60px 130px; align-items: center; gap: 12px;
  padding: 6px 10px; background: none; border: none; text-align: left; cursor: pointer;
  font-size: var(--text-base); color: var(--color-text);
}
.h-abandon {
  padding: 6px 12px; border: 1px solid #f2c7c3; border-radius: 8px; background: #fff;
  color: #b42318; font-size: 12px; cursor: pointer; white-space: nowrap;
}
.h-abandon:hover { background: #fef3f2; }
.h-main { font-weight: 600; }
.h-unread {
  margin-left: 8px; padding: 1px 6px; border-radius: 6px;
  background: #fef3f2; color: #d92d20; font-size: 11px; font-style: normal; font-weight: 600;
}
.h-meta { font-size: 12px; color: var(--color-text-muted); }
.h-score { color: var(--color-primary); text-align: right; }
.h-time { font-size: 12px; color: var(--color-text-faint); text-align: right; }
.block-label { display: block; margin-bottom: 8px; font-size: 12px; color: #6b7688; }
.empty {
  margin: 0; padding: 18px; background: #fff; border: 1px dashed var(--color-line-strong);
  border-radius: 12px; font-size: var(--text-base); color: var(--color-text-muted);
}
@media (max-width: 860px) {
  .report-cols { grid-template-columns: 1fr; }
  .h-open { grid-template-columns: 1fr 1fr; }
}
</style>
