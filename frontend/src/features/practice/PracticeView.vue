<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import {
  practiceOptions,
  practiceQuestions,
  practiceDaily,
  practiceRecords,
  practiceRecordDetail,
  practiceSimilar,
  practiceSummary,
  submitPracticeAnswer,
  wrongQuestionList,
  updateWrongMastery,
  deleteWrongQuestion
} from '../../api/practice'
import { TOKEN_KEY } from '../../api/http'
import StudyTimer from '../learning/StudyTimer.vue'

const hasToken = ref(Boolean(localStorage.getItem(TOKEN_KEY)))
const tab = ref('daily')
const message = ref('')

// ===== 概览 =====
const summary = ref(null)
async function loadSummary() {
  const res = await practiceSummary()
  if (res.code === 200) summary.value = res.data
}

// ===== 筛选项 =====
const options = reactive({ subjects: [], difficulties: [], chapters: {}, knowledgePoints: {} })
async function loadOptions() {
  const res = await practiceOptions()
  if (res.code === 200 && res.data) {
    options.subjects = res.data.subjects || []
    options.difficulties = res.data.difficulties || []
    options.chapters = res.data.chapters || {}
    options.knowledgePoints = res.data.knowledgePoints || {}
  }
}
const chapterList = computed(() => options.chapters[questionFilter.examSubject] || [])
const pointList = computed(() => options.knowledgePoints[questionFilter.examSubject] || [])
const wrongPointList = computed(() => options.knowledgePoints[wrongFilter.examSubject] || [])

// ===== 练习题 =====
const questionFilter = reactive({ examSubject: '', chapter: '', knowledgePoint: '', difficulty: '', keyword: '' })
const questionPage = reactive({ page: 1, size: 8, total: 0 })
const questions = ref([])
const questionLoading = ref(false)

async function loadQuestions() {
  questionLoading.value = true
  const res = await practiceQuestions({ ...questionFilter, page: questionPage.page, size: questionPage.size })
  if (res.code === 200 && res.data) {
    questions.value = res.data.records || []
    questionPage.total = res.data.total || 0
  } else {
    message.value = res.message || '加载练习题失败'
  }
  questionLoading.value = false
}
function searchQuestions() {
  questionPage.page = 1
  loadQuestions()
}
function resetQuestionFilter() {
  Object.assign(questionFilter, { examSubject: '', chapter: '', knowledgePoint: '', difficulty: '', keyword: '' })
  searchQuestions()
}
function onSubjectChange() {
  questionFilter.chapter = ''
  questionFilter.knowledgePoint = ''
}
function turnQuestionPage(delta) {
  const next = questionPage.page + delta
  if (next < 1 || (next - 1) * questionPage.size >= questionPage.total) return
  questionPage.page = next
  loadQuestions()
}

// ===== 单题练习 =====
const current = ref(null)
const selectedAnswer = ref('')
const answerResult = ref(null)
const submitting = ref(false)
const sessionAnswers = ref([])
const sessionCorrect = computed(() => sessionAnswers.value.filter((a) => a.correct).length)
const sessionAccuracy = computed(() =>
  sessionAnswers.value.length ? Math.round((sessionCorrect.value / sessionAnswers.value.length) * 100) : 0
)
const sessionWrong = computed(() => sessionAnswers.value.filter((a) => !a.correct))

// ===== 客观题选项键处理（支持单选/多选）=====
function isMultiType(qType) {
  const t = (qType || '').toUpperCase()
  return t.includes('多选') || t.includes('MULTIPLE')
}
function answerKeys(answer) {
  return String(answer || '').toUpperCase().split('').filter((c) => /[A-H]/.test(c)).sort().join('')
}
function toggleKeys(currentKeys, key, multi) {
  if (!multi) return key
  const set = new Set(answerKeys(currentKeys).split('').filter(Boolean))
  if (set.has(key)) set.delete(key)
  else set.add(key)
  return [...set].sort().join('')
}
const currentMulti = computed(() => isMultiType(current.value?.qType))
const dailyMulti = computed(() => isMultiType(dailyCurrent.value?.qType))

function openQuestion(question) {
  current.value = question
  selectedAnswer.value = ''
  answerResult.value = null
}
function closeQuestion() {
  current.value = null
  answerResult.value = null
}
async function submitAnswer() {
  if (!selectedAnswer.value || submitting.value || !current.value) return
  submitting.value = true
  const res = await submitPracticeAnswer({ questionId: current.value.id, userAnswer: selectedAnswer.value })
  if (res.code === 200) {
    answerResult.value = res.data
    sessionAnswers.value.push({ ...res.data, knowledgePoint: current.value.knowledgePoint, examSubject: current.value.examSubject })
    if (!res.data.correct) current.value.wrong = true
    loadSummary()
  } else {
    message.value = res.message || '提交答案失败'
  }
  submitting.value = false
}
function nextQuestion() {
  const list = questions.value
  const index = list.findIndex((q) => q.id === current.value?.id)
  if (index >= 0 && index + 1 < list.length) {
    openQuestion(list[index + 1])
  } else {
    closeQuestion()
    message.value = '本页题目已练完，可翻页或调整筛选条件继续练习'
  }
}

// ===== 专项练习 =====
const special = ref(null)
async function openSimilar(questionId) {
  special.value = { records: [], loading: true }
  const res = await practiceSimilar(questionId, 6)
  special.value = { records: res.code === 200 ? res.data || [] : [], loading: false, empty: res.code === 200 && !(res.data || []).length }
}
function closeSimilar() {
  special.value = null
}

// ===== 错题本 =====
const wrongFilter = reactive({ examSubject: '', knowledgePoint: '', masteryLevel: '' })
const wrongPage = reactive({ page: 1, size: 8, total: 0 })
const wrongList = ref([])
const wrongLoading = ref(false)
const wrongDetail = ref(null)
const masteryLevels = [
  { value: '', label: '全部状态' },
  { value: 'UNMASTERED', label: '仍不会' },
  { value: 'REVIEWING', label: '复习中' },
  { value: 'MASTERED', label: '已掌握' }
]
const masteryText = (level) => ({ MASTERED: '已掌握', UNMASTERED: '仍不会', REVIEWING: '复习中' }[level] || '仍不会')

async function loadWrong() {
  wrongLoading.value = true
  const res = await wrongQuestionList({ ...wrongFilter, page: wrongPage.page, size: wrongPage.size })
  if (res.code === 200 && res.data) {
    wrongList.value = res.data.records || []
    wrongPage.total = res.data.total || 0
  } else {
    message.value = res.message || '加载错题本失败'
  }
  wrongLoading.value = false
}
function searchWrong() {
  wrongPage.page = 1
  loadWrong()
}
function resetWrongFilter() {
  Object.assign(wrongFilter, { examSubject: '', knowledgePoint: '', masteryLevel: '' })
  searchWrong()
}
function turnWrongPage(delta) {
  const next = wrongPage.page + delta
  if (next < 1 || (next - 1) * wrongPage.size >= wrongPage.total) return
  wrongPage.page = next
  loadWrong()
}
function openWrongDetail(item) {
  wrongDetail.value = item
}
async function markMastery(level) {
  if (!wrongDetail.value) return
  const res = await updateWrongMastery(wrongDetail.value.id, level)
  if (res.code === 200) {
    wrongDetail.value = res.data
    message.value = level === 'MASTERED' ? '已标记为已掌握，可在筛选中查看' : '已更新掌握状态'
    loadWrong()
    loadSummary()
  } else {
    message.value = res.message || '更新失败'
  }
}
async function removeWrong() {
  if (!wrongDetail.value) return
  const res = await deleteWrongQuestion(wrongDetail.value.id)
  if (res.code === 200) {
    wrongDetail.value = null
    message.value = '已从错题本移除'
    loadWrong()
    loadSummary()
  } else {
    message.value = res.message || '删除失败'
  }
}

// ===== 练习记录 =====
const recordPage = reactive({ page: 1, size: 10, total: 0 })
const records = ref([])
const onlyWrong = ref(false)
const recordToday = ref(false)
const recordLoading = ref(false)
const recordDetail = ref(null)
async function loadRecords() {
  recordLoading.value = true
  const res = await practiceRecords({
    page: recordPage.page,
    size: recordPage.size,
    onlyWrong: onlyWrong.value ? true : '',
    today: recordToday.value ? true : ''
  })
  if (res.code === 200 && res.data) {
    records.value = res.data.records || []
    recordPage.total = res.data.total || 0
  } else {
    message.value = res.message || '加载练习记录失败'
  }
  recordLoading.value = false
}
function turnRecordPage(delta) {
  const next = recordPage.page + delta
  if (next < 1 || (next - 1) * recordPage.size >= recordPage.total) return
  recordPage.page = next
  loadRecords()
}

// ===== 每日一练 =====
const dailyConfig = reactive({ count: 10, examSubject: '', difficulty: '' })
const daily = ref(null)
const dailyAnswer = ref('')
const dailyResult = ref(null)
const dailySubmitting = ref(false)
const dailyCurrent = computed(() => (daily.value ? daily.value.list[daily.value.index] : null))
const dailyCorrect = computed(() => (daily.value ? daily.value.answers.filter((a) => a.correct).length : 0))
const dailyAccuracy = computed(() =>
  daily.value && daily.value.list.length ? Math.round((dailyCorrect.value / daily.value.list.length) * 100) : 0
)
const dailyWrongList = computed(() => (daily.value ? daily.value.answers.filter((a) => !a.correct) : []))

async function startDaily() {
  const count = Number(dailyConfig.count)
  if (!Number.isInteger(count) || count < 1 || count > 50) {
    message.value = '出题数量需为 1-50 的整数'
    return
  }
  const res = await practiceDaily({ count, examSubject: dailyConfig.examSubject, difficulty: dailyConfig.difficulty })
  if (res.code !== 200) {
    message.value = res.message || '抽题失败'
    return
  }
  if (!res.data || !res.data.length) {
    message.value = '没有符合条件的题目，请调整筛选或先初始化题库'
    return
  }
  daily.value = { list: res.data, index: 0, answers: [], finished: false }
  dailyAnswer.value = ''
  dailyResult.value = null
}
async function submitDaily() {
  if (!dailyAnswer.value || dailySubmitting.value || !dailyCurrent.value) return
  dailySubmitting.value = true
  const res = await submitPracticeAnswer({ questionId: dailyCurrent.value.id, userAnswer: dailyAnswer.value })
  if (res.code === 200) {
    dailyResult.value = res.data
    daily.value.answers.push(res.data)
  } else {
    message.value = res.message || '提交答案失败'
  }
  dailySubmitting.value = false
}
function nextDaily() {
  if (daily.value.index + 1 < daily.value.list.length) {
    daily.value.index++
    dailyAnswer.value = ''
    dailyResult.value = null
  } else {
    daily.value.finished = true
    loadSummary()
  }
}
function quitDaily() {
  daily.value = null
  dailyResult.value = null
  loadSummary()
}

async function openRecordDetail(item) {
  recordDetail.value = { loading: true }
  const res = await practiceRecordDetail(item.id)
  if (res.code === 200 && res.data) {
    recordDetail.value = res.data
  } else {
    recordDetail.value = { loading: false, error: res.message || '加载题目详情失败（接口未生效？请重启后端）' }
  }
}
// 顶部统计卡点击：跳到对应明细
function goRecords({ wrong = false, today = false } = {}) {
  onlyWrong.value = wrong
  recordToday.value = today
  recordPage.page = 1
  switchTab('records')
}
function goWrong(mastery = '') {
  Object.assign(wrongFilter, { examSubject: '', knowledgePoint: '', masteryLevel: mastery })
  wrongPage.page = 1
  switchTab('wrong')
}

function switchTab(next) {
  tab.value = next
  if (next === 'wrong') loadWrong()
  if (next === 'records') loadRecords()
}
function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '—'
}
const sourceText = (source) => ({ AI: 'AI 变式', MOCK_WRONG: '模考错题', WRONG_BOOK: '错题重练', BANK: '题库' }[source] || '')
const sourceClass = (source) => ({ AI: 'ai-tag', MOCK_WRONG: 'wrong-tag', WRONG_BOOK: 'wrong-tag' }[source] || '')
function goSpecial(questionId) {
  wrongDetail.value = null
  recordDetail.value = null
  current.value = null
  openSimilar(questionId)
}

onMounted(() => {
  if (!hasToken.value) return
  loadSummary()
  loadOptions()
  loadQuestions()
})
</script>


<template>
  <div class="practice">
    <StudyTimer
      v-if="hasToken && (current || (tab === 'daily' && daily && !daily.finished))"
      source="PRACTICE"
      :subject="current?.examSubject || dailyCurrent?.examSubject || ''"
      automatic
    />
    <header class="hero">
      <div class="hero-text">
        <h1>刷题训练与错题本</h1>
        <p class="sub">练习 → 判题 → 自动收录错题 → 同知识点再练，形成完整训练闭环。</p>
      </div>
      <div class="hero-stats">
        <button class="stat" type="button" title="查看全部练习记录" @click="goRecords()"><strong>{{ summary?.total ?? 0 }}</strong><span>累计练习</span></button>
        <button class="stat" type="button" title="查看答错记录" @click="goRecords({ wrong: true })"><strong>{{ summary?.accuracy ?? 0 }}%</strong><span>总正确率</span></button>
        <button class="stat" type="button" title="查看今日练习记录" @click="goRecords({ today: true })"><strong>{{ summary?.todayCount ?? 0 }}</strong><span>今日练习</span></button>
        <button class="stat" type="button" title="查看全部错题" @click="goWrong()"><strong>{{ summary?.wrongTotal ?? 0 }}</strong><span>错题总数</span></button>
        <button class="stat" type="button" title="查看已掌握错题" @click="goWrong('MASTERED')"><strong>{{ summary?.masteredCount ?? 0 }}</strong><span>已掌握</span></button>
      </div>
    </header>

    <div v-if="!hasToken" class="empty">
      未检测到登录状态。请先打开 <a class="inline-link" href="/">主应用</a> 登录，再回到本页刷题。
    </div>

    <template v-else>
      <nav class="tabs">
        <button :class="{ active: tab === 'daily' }" type="button" @click="switchTab('daily')">每日一练</button>
        <button :class="{ active: tab === 'practice' }" type="button" @click="switchTab('practice')">题库练习</button>
        <button :class="{ active: tab === 'wrong' }" type="button" @click="switchTab('wrong')">错题本</button>
        <button :class="{ active: tab === 'records' }" type="button" @click="switchTab('records')">练习记录</button>
      </nav>
      <p v-if="message" class="notice" @click="message = ''">{{ message }}</p>

      <!-- 题库练习 -->
      <section v-if="tab === 'practice'">
        <div class="filter">
          <label>
            <span>科目</span>
            <select v-model="questionFilter.examSubject" @change="onSubjectChange">
              <option value="">全部科目</option>
              <option v-for="s in options.subjects" :key="s" :value="s">{{ s }}</option>
            </select>
          </label>
          <label>
            <span>章节</span>
            <select v-model="questionFilter.chapter">
              <option value="">全部章节</option>
              <option v-for="c in chapterList" :key="c" :value="c">{{ c }}</option>
            </select>
          </label>
          <label>
            <span>知识点</span>
            <select v-model="questionFilter.knowledgePoint">
              <option value="">全部知识点</option>
              <option v-for="k in pointList" :key="k" :value="k">{{ k }}</option>
            </select>
          </label>
          <label>
            <span>难度</span>
            <select v-model="questionFilter.difficulty">
              <option value="">全部难度</option>
              <option v-for="d in options.difficulties" :key="d" :value="d">{{ d }}</option>
            </select>
          </label>
          <label class="grow">
            <span>题干关键词</span>
            <input v-model="questionFilter.keyword" type="text" placeholder="如：极限 / 二分查找" @keyup.enter="searchQuestions" />
          </label>
          <button class="primary" type="button" @click="searchQuestions">筛选</button>
          <button class="ghost" type="button" @click="resetQuestionFilter">重置</button>
        </div>
        <p class="tip">题库会持续收录模考错题导入题与 AI 同知识点变式题，可像普通题目一样筛选练习。</p>

        <!-- 练习结果 -->
        <section v-if="sessionAnswers.length" class="session">
          <div class="session-head">
            <h2>本轮练习结果</h2>
            <div class="session-nums">
              <span>共 {{ sessionAnswers.length }} 题</span>
              <span>答对 {{ sessionCorrect }}</span>
              <strong>正确率 {{ sessionAccuracy }}%</strong>
            </div>
          </div>
          <div v-if="sessionWrong.length" class="session-wrong">
            <p class="session-wrong-title">答错题目（已自动进入错题本）：</p>
            <ul>
              <li v-for="(item, i) in sessionWrong" :key="i">
                <span>{{ item.questionText }}</span>
                <em>你的答案 {{ item.userAnswer }} · 正确答案 {{ item.correctAnswer }}</em>
              </li>
            </ul>
          </div>
          <p v-else class="all-right">本轮全部答对，保持状态！</p>
          <button class="link" type="button" @click="sessionAnswers = []">清空本轮记录</button>
        </section>

        <p v-if="questionLoading" class="empty">加载中…</p>
        <p v-else-if="!questions.length" class="empty">
          没有符合条件的题目。请先执行数据库脚本 docs/sql/modules/02-practice.sql 初始化演示题库。
        </p>
        <div v-else class="question-grid">
          <article v-for="q in questions" :key="q.id" class="question-card">
            <div class="tags">
              <span class="tag subject">{{ q.examSubject }}</span>
              <span class="tag">{{ q.chapter }}</span>
              <span class="tag point">{{ q.knowledgePoint }}</span>
              <span class="tag difficulty">{{ q.difficulty }}</span>
              <span v-if="q.source && q.source !== 'BANK'" :class="['tag', sourceClass(q.source)]">{{ sourceText(q.source) }}</span>
              <span v-if="q.wrong" class="tag wrong-tag">错题本</span>
            </div>
            <p class="question-text">{{ q.questionText }}</p>
            <div class="question-foot">
              <span class="meta">{{ q.qType }} · {{ q.options.length }} 个选项</span>
              <div class="actions">
                <button class="ghost small" type="button" @click="openSimilar(q.id)">同类题</button>
                <button class="primary small" type="button" @click="openQuestion(q)">开始练习</button>
              </div>
            </div>
          </article>
        </div>
        <div class="pager">
          <button class="ghost" type="button" :disabled="questionPage.page <= 1" @click="turnQuestionPage(-1)">上一页</button>
          <span>第 {{ questionPage.page }} 页 · 共 {{ questionPage.total }} 题</span>
          <button class="ghost" type="button" :disabled="questionPage.page * questionPage.size >= questionPage.total" @click="turnQuestionPage(1)">下一页</button>
        </div>
      </section>

      <!-- 错题本 -->
      <section v-else-if="tab === 'wrong'">
        <div class="filter">
          <label>
            <span>科目</span>
            <select v-model="wrongFilter.examSubject">
              <option value="">全部科目</option>
              <option v-for="s in options.subjects" :key="s" :value="s">{{ s }}</option>
            </select>
          </label>
          <label>
            <span>知识点</span>
            <select v-model="wrongFilter.knowledgePoint">
              <option value="">全部知识点</option>
              <option v-for="k in (wrongFilter.examSubject ? wrongPointList : [])" :key="k" :value="k">{{ k }}</option>
            </select>
          </label>
          <label>
            <span>掌握状态</span>
            <select v-model="wrongFilter.masteryLevel">
              <option v-for="m in masteryLevels" :key="m.value" :value="m.value">{{ m.label }}</option>
            </select>
          </label>
          <button class="primary" type="button" @click="searchWrong">筛选</button>
          <button class="ghost" type="button" @click="resetWrongFilter">重置</button>
        </div>
        <p class="tip">提示：选择科目后可按该科目的知识点筛选；标记“已掌握”后可用掌握状态过滤。</p>

        <p v-if="wrongLoading" class="empty">加载中…</p>
        <p v-else-if="!wrongList.length" class="empty">错题本空空如也，去“题库练习”做几道题吧。</p>
        <div v-else class="question-grid">
          <article v-for="w in wrongList" :key="w.id" class="question-card wrong-card">
            <div class="tags">
              <span class="tag subject">{{ w.examSubject }}</span>
              <span class="tag point">{{ w.knowledgePoint }}</span>
              <span :class="['tag', 'mastery', w.masteryLevel === 'MASTERED' ? 'mastered' : 'unmastered']">{{ masteryText(w.masteryLevel) }}</span>
            </div>
            <p class="question-text">{{ w.questionText }}</p>
            <div class="question-foot">
              <span class="meta">答错 {{ w.wrongCount }} 次 · 复习 {{ w.reviewCount }} 次</span>
              <div class="actions">
                <button class="ghost small" type="button" @click="goSpecial(w.questionId)">专项练习</button>
                <button class="primary small" type="button" @click="openWrongDetail(w)">查看详情</button>
              </div>
            </div>
          </article>
        </div>
        <div class="pager">
          <button class="ghost" type="button" :disabled="wrongPage.page <= 1" @click="turnWrongPage(-1)">上一页</button>
          <span>第 {{ wrongPage.page }} 页 · 共 {{ wrongPage.total }} 道错题</span>
          <button class="ghost" type="button" :disabled="wrongPage.page * wrongPage.size >= wrongPage.total" @click="turnWrongPage(1)">下一页</button>
        </div>
      </section>

      <!-- 练习记录 -->
      <section v-else-if="tab === 'records'">
        <div class="filter">
          <label class="check">
            <input v-model="onlyWrong" type="checkbox" @change="recordPage.page = 1; loadRecords()" />
            <span>只看答错</span>
          </label>
          <label class="check">
            <input v-model="recordToday" type="checkbox" @change="recordPage.page = 1; loadRecords()" />
            <span>只看今天</span>
          </label>
          <button class="ghost" type="button" @click="loadRecords">刷新</button>
        </div>
        <p v-if="recordLoading" class="empty">加载中…</p>
        <p v-else-if="!records.length" class="empty">暂无练习记录</p>
        <div v-else class="record-table">
          <div class="record-row record-head">
            <span>题目</span><span>作答</span><span>结果</span><span>时间</span>
          </div>
          <div v-for="r in records" :key="r.id" class="record-row clickable" title="点击查看题目详情" @click="openRecordDetail(r)">
            <span>
              <b>{{ r.questionText }}</b>
              <em>{{ r.examSubject }} · {{ r.knowledgePoint }} · {{ r.difficulty }}</em>
            </span>
            <span>我的 {{ r.userAnswer }} / 正确 {{ r.correctAnswer }}</span>
            <span :class="r.correct ? 'ok' : 'fail'">{{ r.correct ? '正确' : '错误' }}</span>
            <span class="meta">{{ formatTime(r.answerTime) }}</span>
          </div>
        </div>
        <div class="pager">
          <button class="ghost" type="button" :disabled="recordPage.page <= 1" @click="turnRecordPage(-1)">上一页</button>
          <span>第 {{ recordPage.page }} 页 · 共 {{ recordPage.total }} 条</span>
          <button class="ghost" type="button" :disabled="recordPage.page * recordPage.size >= recordPage.total" @click="turnRecordPage(1)">下一页</button>
        </div>
      </section>

      <!-- 每日一练 -->
      <section v-else>
        <div v-if="!daily" class="daily-config">
          <div class="filter">
            <label>
              <span>出题数量（1-50）</span>
              <input v-model.number="dailyConfig.count" type="number" min="1" max="50" />
            </label>
            <label>
              <span>科目（可选）</span>
              <select v-model="dailyConfig.examSubject">
                <option value="">全部科目</option>
                <option v-for="s in options.subjects" :key="s" :value="s">{{ s }}</option>
              </select>
            </label>
            <label>
              <span>难度（可选）</span>
              <select v-model="dailyConfig.difficulty">
                <option value="">全部难度</option>
                <option v-for="d in options.difficulties" :key="d" :value="d">{{ d }}</option>
              </select>
            </label>
            <button class="primary" type="button" @click="startDaily">开始今日训练</button>
          </div>
          <p class="tip">系统按你的设置组卷：一部分来自你的模考错题（不足时用日常错题补齐），一部分由 AI 围绕这些错题生成同知识点变式题，剩余从题库补齐；答错自动进入错题本。</p>
        </div>

        <template v-else-if="!daily.finished">
          <div class="daily-progress">
            <span>第 {{ daily.index + 1 }} / {{ daily.list.length }} 题 · 已答对 {{ dailyCorrect }}</span>
            <div class="bar"><i :style="{ width: ((daily.index + (dailyResult ? 1 : 0)) / daily.list.length * 100) + '%' }"></i></div>
            <button class="link" type="button" @click="quitDaily">退出本轮</button>
          </div>
          <div class="question-card daily-card">
            <div class="tags">
              <span class="tag subject">{{ dailyCurrent.examSubject }}</span>
              <span class="tag">{{ dailyCurrent.chapter }}</span>
              <span class="tag point">{{ dailyCurrent.knowledgePoint }}</span>
              <span class="tag difficulty">{{ dailyCurrent.difficulty }}</span>
              <span v-if="dailyMulti" class="tag">多选题 · 可多选</span>
              <span v-if="dailyCurrent.source && dailyCurrent.source !== 'BANK'" :class="['tag', sourceClass(dailyCurrent.source)]">{{ sourceText(dailyCurrent.source) }}</span>
            </div>
            <p class="question-text">{{ dailyCurrent.questionText }}</p>
            <div class="option-list">
              <button
                v-for="opt in dailyCurrent.options"
                :key="opt.key"
                :class="['option', {
                  selected: answerKeys(dailyAnswer).includes(opt.key),
                  right: dailyResult && answerKeys(dailyResult.correctAnswer).includes(opt.key),
                  mine: dailyResult && !dailyResult.correct && answerKeys(dailyResult.userAnswer).includes(opt.key)
                }]"
                type="button"
                :disabled="!!dailyResult"
                @click="dailyAnswer = toggleKeys(dailyAnswer, opt.key, dailyMulti)"
              >
                <span class="opt-key">{{ opt.key }}</span>
                <span class="opt-text">{{ opt.text }}</span>
              </button>
            </div>
            <button v-if="!dailyResult" class="primary submit" type="button" :disabled="!dailyAnswer || dailySubmitting" @click="submitDaily">
              {{ dailySubmitting ? '判题中…' : '提交答案' }}
            </button>
            <div v-else :class="['result', dailyResult.correct ? 'success' : 'failure']">
              <h3>{{ dailyResult.correct ? '回答正确！' : '回答错误' }}</h3>
              <p>正确答案：<b>{{ dailyResult.correctAnswer }}</b>&nbsp;&nbsp;你的答案：<b>{{ dailyResult.userAnswer }}</b></p>
              <p v-if="dailyResult.newlyAdded" class="auto">已自动加入错题本</p>
              <p v-else-if="!dailyResult.correct" class="auto">错题已更新，累计答错 {{ dailyResult.wrongCount }} 次</p>
              <div class="analysis">
                <h4>解析</h4>
                <p>{{ dailyResult.analysis || '暂无解析' }}</p>
              </div>
              <div class="result-actions">
                <button class="primary" type="button" @click="nextDaily">{{ daily.index + 1 < daily.list.length ? '下一题' : '查看成绩' }}</button>
              </div>
            </div>
          </div>
        </template>

        <section v-else class="session">
          <div class="session-head">
            <h2>本轮训练成绩</h2>
            <div class="session-nums">
              <span>共 {{ daily.list.length }} 题</span>
              <span>答对 {{ dailyCorrect }}</span>
              <strong>正确率 {{ dailyAccuracy }}%</strong>
            </div>
          </div>
          <div v-if="dailyWrongList.length" class="session-wrong">
            <p class="session-wrong-title">答错题目（已自动进入错题本）：</p>
            <ul>
              <li v-for="(item, i) in dailyWrongList" :key="i">
                <span>{{ item.questionText }}</span>
                <em>你的答案 {{ item.userAnswer }} · 正确答案 {{ item.correctAnswer }}</em>
              </li>
            </ul>
          </div>
          <p v-else class="all-right">全部答对，今日状态满分！</p>
          <div class="result-actions">
            <button class="primary" type="button" @click="quitDaily(); switchTab('wrong')">去错题本复习</button>
            <button class="ghost" type="button" @click="startDaily">再来一轮</button>
            <button class="link" type="button" @click="quitDaily">返回设置</button>
          </div>
        </section>
      </section>
    </template>

    <!-- 单题练习弹窗 -->
    <div v-if="current" class="overlay" @click.self="closeQuestion">
      <div class="modal">
        <div class="tags">
          <span class="tag subject">{{ current.examSubject }}</span>
          <span class="tag">{{ current.chapter }}</span>
          <span class="tag point">{{ current.knowledgePoint }}</span>
          <span class="tag difficulty">{{ current.difficulty }}</span>
          <span v-if="currentMulti" class="tag">多选题 · 可多选</span>
          <button class="close" type="button" @click="closeQuestion">×</button>
        </div>
        <h2 class="modal-title">{{ current.questionText }}</h2>
        <div class="option-list">
          <button
            v-for="opt in current.options"
            :key="opt.key"
            :class="['option', {
              selected: answerKeys(selectedAnswer).includes(opt.key),
              right: answerResult && answerKeys(answerResult.correctAnswer).includes(opt.key),
              mine: answerResult && !answerResult.correct && answerKeys(answerResult.userAnswer).includes(opt.key)
            }]"
            type="button"
            :disabled="!!answerResult"
            @click="selectedAnswer = toggleKeys(selectedAnswer, opt.key, currentMulti)"
          >
            <span class="opt-key">{{ opt.key }}</span>
            <span class="opt-text">{{ opt.text }}</span>
          </button>
        </div>
        <button v-if="!answerResult" class="primary submit" type="button" :disabled="!selectedAnswer || submitting" @click="submitAnswer">
          {{ submitting ? '判题中…' : '提交答案' }}
        </button>
        <div v-else :class="['result', answerResult.correct ? 'success' : 'failure']">
          <h3>{{ answerResult.correct ? '回答正确！' : '回答错误' }}</h3>
          <p>正确答案：<b>{{ answerResult.correctAnswer }}</b>&nbsp;&nbsp;你的答案：<b>{{ answerResult.userAnswer }}</b></p>
          <p v-if="answerResult.newlyAdded" class="auto">已自动加入错题本</p>
          <p v-else-if="!answerResult.correct" class="auto">错题已更新，累计答错 {{ answerResult.wrongCount }} 次</p>
          <div class="analysis">
            <h4>解析</h4>
            <p>{{ answerResult.analysis || '暂无解析' }}</p>
          </div>
          <div class="result-actions">
            <button class="ghost" type="button" @click="goSpecial(current.id)">同知识点专项练习</button>
            <button class="primary" type="button" @click="nextQuestion">下一题</button>
          </div>
        </div>
      </div>
    </div>

    <!-- 错题详情弹窗 -->
    <div v-if="wrongDetail" class="overlay" @click.self="wrongDetail = null">
      <div class="modal">
        <div class="tags">
          <span class="tag subject">{{ wrongDetail.examSubject }}</span>
          <span class="tag point">{{ wrongDetail.knowledgePoint }}</span>
          <span :class="['tag', 'mastery', wrongDetail.masteryLevel === 'MASTERED' ? 'mastered' : 'unmastered']">{{ masteryText(wrongDetail.masteryLevel) }}</span>
          <button class="close" type="button" @click="wrongDetail = null">×</button>
        </div>
        <h2 class="modal-title">{{ wrongDetail.questionText }}</h2>
        <div class="option-list readonly">
          <div
            v-for="opt in wrongDetail.options"
            :key="opt.key"
            :class="['option', { right: answerKeys(wrongDetail.refAnswer).includes(opt.key), mine: answerKeys(wrongDetail.lastUserAnswer).includes(opt.key) && !answerKeys(wrongDetail.refAnswer).includes(opt.key) }]"
          >
            <span class="opt-key">{{ opt.key }}</span>
            <span class="opt-text">{{ opt.text }}</span>
          </div>
        </div>
        <p class="answer-line">我的原答案：<b class="fail">{{ wrongDetail.lastUserAnswer || '—' }}</b>&nbsp;&nbsp;正确答案：<b class="ok">{{ wrongDetail.refAnswer }}</b></p>
        <p class="meta">答错 {{ wrongDetail.wrongCount }} 次 · 复习 {{ wrongDetail.reviewCount }} 次 · 收录于 {{ formatTime(wrongDetail.addTime) }}</p>
        <div class="analysis">
          <h4>解析</h4>
          <p>{{ wrongDetail.analysis || '暂无解析' }}</p>
        </div>
        <div class="result-actions">
          <button class="primary" type="button" @click="markMastery('MASTERED')">已掌握</button>
          <button class="ghost" type="button" @click="markMastery('UNMASTERED')">仍不会</button>
          <button class="ghost" type="button" @click="goSpecial(wrongDetail.questionId)">专项练习</button>
          <button class="danger" type="button" @click="removeWrong">删除错题</button>
        </div>
      </div>
    </div>

    <!-- 练习记录题目详情弹窗 -->
    <div v-if="recordDetail" class="overlay" @click.self="recordDetail = null">
      <div class="modal">
        <p v-if="recordDetail.loading" class="empty">加载题目详情…</p>
        <template v-else-if="recordDetail.error">
          <div class="result failure">
            <h3>加载失败</h3>
            <p>{{ recordDetail.error }}</p>
            <p class="meta">可能原因：后端未重启（缺少 /api/practice/records/{id} 接口）或这条记录不存在。</p>
          </div>
          <div class="result-actions">
            <button class="ghost" type="button" @click="recordDetail = null">关闭</button>
          </div>
        </template>
        <template v-else>
          <div class="tags">
            <span class="tag subject">{{ recordDetail.examSubject }}</span>
            <span class="tag">{{ recordDetail.chapter }}</span>
            <span class="tag point">{{ recordDetail.knowledgePoint }}</span>
            <span class="tag difficulty">{{ recordDetail.difficulty }}</span>
            <span :class="['tag', recordDetail.correct ? 'mastery mastered' : 'wrong-tag']">{{ recordDetail.correct ? '答对' : '答错' }}</span>
            <button class="close" type="button" @click="recordDetail = null">×</button>
          </div>
          <h2 class="modal-title">{{ recordDetail.questionText }}</h2>
          <div class="option-list readonly">
            <div
              v-for="opt in recordDetail.options"
              :key="opt.key"
              :class="['option', { right: answerKeys(recordDetail.correctAnswer).includes(opt.key), mine: answerKeys(recordDetail.userAnswer).includes(opt.key) && !answerKeys(recordDetail.correctAnswer).includes(opt.key) }]"
            >
              <span class="opt-key">{{ opt.key }}</span>
              <span class="opt-text">{{ opt.text }}</span>
            </div>
          </div>
          <p class="answer-line">我的答案：<b :class="recordDetail.correct ? 'ok' : 'fail'">{{ recordDetail.userAnswer }}</b>&nbsp;&nbsp;正确答案：<b class="ok">{{ recordDetail.correctAnswer }}</b></p>
          <p class="meta">作答时间 {{ formatTime(recordDetail.answerTime) }}</p>
          <div class="analysis">
            <h4>解析</h4>
            <p>{{ recordDetail.analysis || '暂无解析' }}</p>
          </div>
          <div class="result-actions">
            <button class="primary" type="button" @click="goSpecial(recordDetail.questionId)">同知识点专项练习</button>
            <button class="ghost" type="button" @click="recordDetail = null">关闭</button>
          </div>
        </template>
      </div>
    </div>

    <!-- 专项练习弹窗 -->
    <div v-if="special" class="overlay" @click.self="closeSimilar">
      <div class="modal">
        <div class="tags">
          <span class="tag point">AI 同知识点专项练习</span>
          <button class="close" type="button" @click="closeSimilar">×</button>
        </div>
        <p v-if="special.loading" class="empty">查找同类题…</p>
        <p v-else-if="special.empty || !special.records.length" class="empty">该知识点暂无更多同类题</p>
        <div v-else class="special-list">
          <article v-for="q in special.records" :key="q.id" class="special-item">
            <div class="tags">
              <span class="tag subject">{{ q.examSubject }}</span>
              <span class="tag point">{{ q.knowledgePoint }}</span>
              <span class="tag difficulty">{{ q.difficulty }}</span>
              <span v-if="q.source" :class="['tag', sourceClass(q.source)]">{{ sourceText(q.source) }}</span>
            </div>
            <p class="question-text">{{ q.questionText }}</p>
            <button class="primary small" type="button" @click="closeSimilar(); openQuestion(q)">开始练习</button>
          </article>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.practice { max-width: 1080px; margin: 0 auto; padding: 24px 20px 56px; color: var(--color-text); font-size: 14px; }
.hero { display: flex; flex-wrap: wrap; gap: 20px; justify-content: space-between; align-items: center; padding: 24px 26px; border: 1px solid var(--color-line); border-radius: var(--radius-lg); background: var(--color-surface); box-shadow: var(--shadow-xs); }
.hero h1 { margin: 0; font-size: 24px; font-weight: 650; letter-spacing: -.3px; color: var(--color-text); }
.sub { margin: 8px 0 0; font-size: 13px; color: var(--color-text-muted); }
.hero-stats { display: flex; gap: 10px; flex-wrap: wrap; }
.stat { min-width: 84px; padding: 12px 14px; border: 1px solid var(--color-line); border-radius: var(--radius-md); background: var(--brand-50); color: var(--color-text); font: inherit; text-align: center; cursor: pointer; transition: background var(--dur) var(--ease), border-color var(--dur) var(--ease); }
.stat:hover { background: var(--brand-100); border-color: var(--color-primary-line); }
.stat strong { display: block; font-size: 20px; font-weight: 650; color: var(--brand-700); font-variant-numeric: tabular-nums; }
.stat span { font-size: 12px; color: var(--color-text-muted); }
.tabs { display: flex; gap: 8px; margin: 20px 0 14px; }
.tabs button { padding: 8px 18px; border: 1px solid var(--color-line); border-radius: var(--radius-pill); background: var(--color-surface); color: var(--color-text-muted); font-size: 13px; cursor: pointer; transition: all var(--dur) var(--ease); }
.tabs button:hover { border-color: var(--color-primary-line); color: var(--color-primary); }
.tabs button.active { border-color: var(--color-primary-line); background: var(--brand-50); color: var(--brand-700); font-weight: 600; }
.notice { padding: 10px 14px; border-radius: 10px; background: var(--color-warning-soft); border: 1px solid #fde9b8; color: #8a5a00; cursor: pointer; }
.filter { display: flex; flex-wrap: wrap; gap: 12px; align-items: flex-end; padding: 14px 16px; background: var(--color-surface); border: 1px solid var(--color-line); border-radius: 12px; }
.filter label { display: grid; gap: 5px; font-size: 12px; color: var(--color-text-muted); }
.filter label.grow { flex: 1; min-width: 180px; }
.filter input[type='text'], .filter input[type='number'], .filter select { padding: 8px 10px; border: 1px solid var(--color-line-strong); border-radius: 8px; font-size: 13px; background: var(--color-surface); min-width: 120px; }
.filter .check { display: flex; flex-direction: row; align-items: center; gap: 8px; font-size: 13px; }
.primary, .ghost, .danger { padding: 9px 18px; border-radius: 8px; font-size: 13px; cursor: pointer; border: 1px solid transparent; }
.primary { background: var(--color-primary); color: var(--color-surface); }
.primary:disabled { opacity: .5; cursor: not-allowed; }
.ghost { background: var(--color-surface); border-color: var(--color-line-strong); color: var(--color-text-body); }
.danger { background: var(--color-surface); border-color: #fbd5d5; color: var(--color-danger); }
.small { padding: 6px 12px; font-size: 12px; }
.tip { font-size: 12px; color: var(--color-text-muted); }
.empty { padding: 24px; border: 1px dashed var(--color-line-strong); border-radius: 12px; background: var(--color-surface); color: var(--color-text-muted); text-align: center; }
.inline-link { color: var(--color-primary); }
.question-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(320px, 1fr)); gap: 14px; margin-top: 14px; }
.question-card { padding: 16px; border: 1px solid var(--color-line); border-radius: 14px; background: var(--color-surface); display: flex; flex-direction: column; gap: 10px; }
.wrong-card { border-left: 3px solid var(--color-danger); }
.tags { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; }
.tag { padding: 2px 9px; border-radius: 999px; font-size: 11px; background: var(--color-surface-sub); color: var(--color-text-muted); }
.tag.subject { background: var(--brand-50); color: var(--brand-700); }
.tag.point { background: var(--color-success-soft); color: var(--color-success); }
.tag.difficulty { background: var(--color-warning-soft); color: var(--color-warning); }
.tag.wrong-tag { background: var(--color-danger-soft); color: var(--color-danger); }
.tag.ai-tag { background: var(--brand-50); color: var(--brand-700); }
.tag.mastery.mastered { background: var(--color-success-soft); color: var(--color-success); }
.tag.mastery.unmastered { background: var(--color-danger-soft); color: var(--color-danger); }
.question-text { margin: 0; font-size: 14px; line-height: 1.7; flex: 1; }
.question-foot { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
.meta { font-size: 12px; color: var(--color-text-muted); }
.actions { display: flex; gap: 8px; }
.pager { display: flex; align-items: center; justify-content: center; gap: 14px; margin-top: 18px; font-size: 12px; color: var(--color-text-muted); }
.session { margin-top: 14px; padding: 16px 18px; border-radius: 14px; border: 1px solid var(--brand-100); background: var(--brand-50); }
.session-head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 8px; }
.session h2 { margin: 0; font-size: 16px; }
.session-nums { display: flex; gap: 14px; font-size: 13px; color: var(--color-text-body); }
.session-nums strong { color: var(--color-primary); }
.session-wrong ul { margin: 8px 0; padding-left: 18px; }
.session-wrong li { margin-bottom: 6px; line-height: 1.6; }
.session-wrong em { display: block; font-style: normal; font-size: 12px; color: var(--color-danger); }
.session-wrong-title { margin: 10px 0 0; font-size: 13px; }
.all-right { color: var(--color-success); }
.link { border: none; background: none; color: var(--color-text-muted); font-size: 12px; cursor: pointer; padding: 0; }
.record-table { margin-top: 14px; background: var(--color-surface); border: 1px solid var(--color-line); border-radius: 12px; overflow: hidden; }
.record-row { display: grid; grid-template-columns: 2.2fr 1fr 70px 1fr; gap: 12px; padding: 12px 16px; border-top: 1px solid var(--color-surface-sub); align-items: center; font-size: 13px; }
.record-row:first-child { border-top: none; }
.record-row.clickable { cursor: pointer; }
.record-row.clickable:hover { background: var(--brand-50); }
.record-head { background: var(--color-surface-sub); font-size: 12px; color: var(--color-text-muted); }
.record-row b { display: block; font-weight: 500; }
.record-row em { display: block; font-style: normal; font-size: 12px; color: var(--color-text-muted); margin-top: 4px; }
.ok { color: var(--color-success); }
.fail { color: var(--color-danger); }
.overlay { position: fixed; inset: 0; background: rgba(16, 24, 40, .45); display: flex; align-items: center; justify-content: center; padding: 24px; z-index: 60; }
.modal { width: 640px; max-width: 100%; max-height: 86vh; overflow: auto; background: var(--color-surface); border-radius: 16px; padding: 22px 24px; }
.modal-title { margin: 12px 0 16px; font-size: 17px; line-height: 1.7; white-space: pre-wrap; }
.close { margin-left: auto; border: none; background: none; font-size: 22px; color: var(--color-text-faint); cursor: pointer; line-height: 1; }
.option-list { display: grid; gap: 10px; }
.option { display: flex; gap: 12px; align-items: flex-start; padding: 12px 14px; border: 1px solid var(--color-line); border-radius: 10px; background: var(--color-surface-sub); text-align: left; font-size: 14px; cursor: pointer; }
.option:disabled { cursor: default; }
.option.selected { border-color: var(--color-primary); background: var(--brand-50); }
.option.right { border-color: var(--color-success); background: var(--color-success-soft); }
.option.mine { border-color: var(--color-danger); background: var(--color-danger-soft); }
.opt-key { flex: 0 0 24px; height: 24px; border-radius: 50%; background: var(--color-surface-sub); color: var(--color-text-body); display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 600; }
.option.selected .opt-key { background: var(--color-primary); color: var(--color-surface); }
.opt-text { line-height: 1.6; }
.readonly .option { cursor: default; }
.submit { width: 100%; margin-top: 16px; }
.result { margin-top: 16px; padding: 14px 16px; border-radius: 12px; }
.result.success { background: var(--color-success-soft); }
.result.failure { background: var(--color-danger-soft); }
.result h3 { margin: 0 0 8px; font-size: 16px; }
.auto { font-size: 12px; color: var(--color-warning); }
.analysis { margin-top: 12px; padding: 12px 14px; border-radius: 10px; background: var(--color-surface-sub); }
.analysis h4 { margin: 0 0 6px; font-size: 13px; color: var(--color-text-body); }
.analysis p { margin: 0; font-size: 13px; line-height: 1.8; color: var(--color-text-body); }
.result-actions { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 16px; }
.answer-line { font-size: 14px; }
.special-list { display: grid; gap: 12px; margin-top: 12px; }
.special-item { padding: 14px; border: 1px solid var(--color-line); border-radius: 12px; display: grid; gap: 8px; }
.special-item .primary { justify-self: end; }
.daily-config .tip { margin: 10px 4px 0; }
.daily-progress { display: flex; align-items: center; gap: 14px; margin-bottom: 12px; font-size: 13px; color: var(--color-text-body); }
.daily-progress .bar { flex: 1; height: 8px; border-radius: 999px; background: var(--color-line); overflow: hidden; }
.daily-progress .bar i { display: block; height: 100%; border-radius: 999px; background: var(--color-primary); transition: width .3s; }
.daily-card { margin-top: 0; }
@media (max-width: 720px) {
  .record-row { grid-template-columns: 1fr; gap: 4px; }
  .record-head { display: none; }
}
</style>
