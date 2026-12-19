<script setup>
import { onMounted, ref } from 'vue'
import { getMockReport } from '../api'
import { useProtectedImages } from '../protected-images'

const props = defineProps({
  examId: { type: Number, required: true }
})

const emit = defineEmits(['back', 'history'])
const { previews: answerImages, load: loadAnswerImage } = useProtectedImages()

const report = ref(null)
const loading = ref(false)
const message = ref('')

async function loadReport() {
  loading.value = true
  message.value = ''
  const res = await getMockReport(props.examId)
  if (res.code === 200) {
    report.value = res.data
    for (const question of report.value.questions || []) {
      if (question.qType === 'SUBJECTIVE' && question.imageUrl) {
        loadAnswerImage(question.id, question.imageUrl)
      }
    }
  } else {
    message.value = res.message || '加载成绩报告失败'
  }
  loading.value = false
}

onMounted(loadReport)

function typeText(type) {
  return {
    SINGLE: '单选题',
    MULTIPLE: '多选题',
    JUDGE: '判断题',
    SUBJECTIVE: '主观题'
  }[type] || type
}

function referenceKeys(question) {
  return new Set(
    String(question.referenceAnswer || '')
      .toUpperCase()
      .split(/[^A-Z0-9]/)
      .filter(Boolean)
  )
}

function optionClass(question, option) {
  const key = String(option.key).toUpperCase()
  const correct = referenceKeys(question).has(key)
  const chosen = String(question.userAnswer || '')
    .toUpperCase()
    .split(/[^A-Z0-9]/)
    .filter(Boolean)
    .includes(key)
  return {
    correct,
    chosen,
    wrong: chosen && !correct
  }
}

function scoreText(value) {
  if (value == null) return '—'
  return Number.isInteger(value) ? String(value) : value.toFixed(1)
}
</script>

<template>
  <section class="report">
    <p v-if="message" class="message">{{ message }}</p>
    <p v-if="loading" class="empty">正在生成成绩报告…</p>

    <template v-else-if="report">
      <div class="hero">
        <div class="hero-score">
          <span class="num">{{ scoreText(report.score) }}</span>
          <span class="total">/ {{ scoreText(report.totalScore) }} 分</span>
        </div>
        <div class="hero-info">
          <h2>{{ report.paperName }}</h2>
          <p>{{ report.examSubject || '综合' }} · 开考 {{ report.startTime || '—' }} · 交卷 {{ report.submitTime || '—' }}</p>
          <p class="summary">{{ report.overallComment }}</p>
        </div>
        <div class="hero-actions">
          <button class="ghost" type="button" @click="emit('history')">历史记录</button>
          <button class="ghost" type="button" @click="emit('back')">返回列表</button>
        </div>
      </div>

      <div class="stats">
        <div class="stat">
          <p class="stat-num">{{ scoreText(report.objectiveScore) }}<em>/{{ scoreText(report.objectiveTotalScore) }}</em></p>
          <p class="stat-label">客观题得分</p>
        </div>
        <div class="stat">
          <p class="stat-num">{{ scoreText(report.objectiveAccuracy) }}<em>%</em></p>
          <p class="stat-label">客观题正确率（{{ report.objectiveCorrectCount }}/{{ report.objectiveQuestionCount }}）</p>
        </div>
        <div class="stat">
          <p class="stat-num">{{ scoreText(report.subjectiveScore) }}<em>/{{ scoreText(report.subjectiveTotalScore) }}</em></p>
          <p class="stat-label">主观题得分</p>
        </div>
        <div class="stat">
          <p class="stat-num">{{ report.durationUsedMinutes ?? 0 }}<em>分钟</em></p>
          <p class="stat-label">本次用时</p>
        </div>
      </div>

      <div class="accuracy">
        <div class="accuracy-head">
          <span>客观题正确率</span>
          <strong>{{ scoreText(report.objectiveAccuracy) }}%</strong>
        </div>
        <div class="accuracy-bar">
          <div :style="{ width: (report.objectiveAccuracy || 0) + '%' }"></div>
        </div>
      </div>

      <h3 class="section-title">逐题结果</h3>
      <div class="questions">
        <article v-for="question in report.questions" :key="question.id" class="question">
          <header>
            <span class="no">{{ question.questionNo }}</span>
            <span class="type">{{ typeText(question.qType) }}</span>
            <span
              v-if="question.qType !== 'SUBJECTIVE'"
              :class="['result', question.correct ? 'right' : 'wrong']"
            >{{ question.correct ? '答对' : '答错' }}</span>
            <span v-else class="result subjective">{{ question.gradeSource === 'AI' ? 'AI 批改' : '规则评分' }}</span>
            <span class="score">{{ scoreText(question.scoreObtain) }} / {{ scoreText(question.maxScore) }} 分</span>
          </header>

          <p class="stem">{{ question.questionText }}</p>

          <div v-if="question.qType !== 'SUBJECTIVE' && question.options.length" class="options">
            <div
              v-for="option in question.options"
              :key="option.key"
              :class="['option', optionClass(question, option)]"
            >
              <span class="opt-key">{{ option.key }}</span>
              <span class="opt-text">{{ option.text }}</span>
              <span v-if="optionClass(question, option).correct" class="flag">正确答案</span>
              <span v-if="optionClass(question, option).wrong" class="flag wrong-flag">你的选择</span>
            </div>
          </div>

          <div class="answer-grid">
            <div class="answer-block">
              <span class="answer-label">你的答案</span>
              <p>{{ question.userAnswer || '未作答' }}</p>
              <img
                v-if="question.qType === 'SUBJECTIVE' && answerImages[question.id]"
                class="answer-image"
                :src="answerImages[question.id]"
                alt="原作答图片"
              />
            </div>
            <div class="answer-block reference">
              <span class="answer-label">参考答案</span>
              <p>{{ question.referenceAnswer || '—' }}</p>
            </div>
          </div>

          <div v-if="question.qType === 'SUBJECTIVE'" class="ai-box">
            <p><span class="ai-label">评语</span>{{ question.aiComment || '暂无评语' }}</p>
            <p><span class="ai-label">改进建议</span>{{ question.improvement || '暂无建议' }}</p>
            <p v-if="question.ocrText" class="ocr-line"><span class="ai-label">OCR 文本</span>{{ question.ocrText }}</p>
          </div>

          <p v-if="question.analysis" class="analysis"><span class="analysis-label">解析</span>{{ question.analysis }}</p>
        </article>
      </div>
    </template>
  </section>
</template>

<style scoped>
.report {
  max-width: 1100px;
  margin: 0 auto;
}
.message {
  margin: 0 0 14px;
  padding: 10px 12px;
  border-radius: 9px;
  background: #fff7e8;
  border: 1px solid #f5d9a8;
  font-size: 13px;
  color: #8a5a00;
}
.empty {
  padding: 20px;
  background: #ffffff;
  border: 1px dashed var(--color-line-strong);
  border-radius: 12px;
  font-size: 13px;
  color: var(--color-text-muted);
}
.hero {
  display: flex;
  align-items: center;
  gap: 24px;
  padding: 24px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 16px;
}
.hero-score {
  display: flex;
  align-items: baseline;
  gap: 6px;
  min-width: 150px;
  color: var(--color-primary);
}
.hero-score .num {
  font-size: 46px;
  font-weight: 700;
  line-height: 1;
}
.hero-score .total {
  font-size: 13px;
  color: var(--color-text-muted);
}
.hero-info {
  flex: 1;
}
.hero-info h2 {
  margin: 0 0 6px;
  font-size: 19px;
  color: var(--color-text);
}
.hero-info p {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
.hero-info .summary {
  margin-top: 8px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--color-text-body);
}
.hero-actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.ghost {
  padding: 8px 16px;
  border: 1px solid var(--color-line-strong);
  border-radius: 8px;
  background: #ffffff;
  color: var(--color-text-body);
  font-size: 13px;
  cursor: pointer;
  white-space: nowrap;
}
.stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-top: 14px;
}
.stat {
  padding: 16px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 12px;
  text-align: center;
}
.stat-num {
  margin: 0 0 6px;
  font-size: 24px;
  font-weight: 600;
  color: var(--color-primary);
}
.stat-num em {
  font-style: normal;
  font-size: 12px;
  color: var(--color-text-muted);
}
.stat-label {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
.accuracy {
  margin-top: 14px;
  padding: 16px 18px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 12px;
}
.accuracy-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  color: var(--color-text-body);
}
.accuracy-head strong {
  color: var(--color-primary);
}
.accuracy-bar {
  height: 8px;
  margin-top: 10px;
  border-radius: 999px;
  background: var(--color-surface-sub);
  overflow: hidden;
}
.accuracy-bar div {
  height: 100%;
  background: linear-gradient(90deg, var(--color-primary), var(--color-primary));
}
.section-title {
  margin: 22px 0 12px;
  font-size: 16px;
  color: var(--color-text);
}
.questions {
  display: grid;
  gap: 14px;
}
.question {
  padding: 18px 20px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
}
.question header {
  display: flex;
  align-items: center;
  gap: 10px;
}
.no {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: var(--color-primary);
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
}
.type {
  padding: 1px 9px;
  border-radius: 999px;
  background: var(--brand-50);
  color: var(--brand-700);
  font-size: 11px;
}
.result {
  padding: 1px 9px;
  border-radius: 999px;
  font-size: 11px;
}
.result.right {
  background: #ecfdf3;
  color: #067647;
}
.result.wrong {
  background: #fef3f2;
  color: #b42318;
}
.result.subjective {
  background: #f4f0ff;
  color: #5b3cc4;
}
.score {
  margin-left: auto;
  font-size: 13px;
  color: var(--color-primary);
  font-weight: 600;
}
.stem {
  margin: 12px 0;
  font-size: 14px;
  line-height: 1.8;
  color: var(--color-text);
  white-space: pre-wrap;
}
.options {
  display: grid;
  gap: 8px;
  margin-bottom: 14px;
}
.option {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border: 1px solid var(--color-line);
  border-radius: 9px;
  background: #fbfcfe;
  font-size: 13px;
  color: var(--color-text-body);
}
.option.correct {
  border-color: #b7e3c8;
  background: #ecfdf3;
  color: #067647;
}
.option.wrong {
  border-color: #f5c2be;
  background: #fef3f2;
  color: #b42318;
}
.opt-key {
  font-weight: 600;
}
.flag {
  margin-left: auto;
  font-size: 11px;
  color: #067647;
}
.wrong-flag {
  color: #b42318;
}
.answer-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
.answer-block {
  padding: 10px 12px;
  border: 1px solid var(--color-surface-sub);
  border-radius: 9px;
  background: #fbfcfe;
}
.answer-block p {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--color-text);
  white-space: pre-wrap;
}
.answer-block.reference p {
  color: var(--brand-700);
}
.answer-image {
  display: block;
  margin-top: 10px;
  max-width: 220px;
  max-height: 160px;
  border: 1px solid var(--color-line);
  border-radius: 8px;
}
.answer-label {
  font-size: 11px;
  color: var(--color-text-muted);
}
.ai-box {
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px solid #dcd3ff;
  border-radius: 10px;
  background: #f8f5ff;
}
.ai-box p {
  margin: 0 0 8px;
  font-size: 13px;
  line-height: 1.7;
  color: #3f3557;
}
.ai-box p:last-child {
  margin-bottom: 0;
}
.ai-label,
.analysis-label {
  display: inline-block;
  margin-right: 8px;
  padding: 1px 7px;
  border-radius: 999px;
  background: #ede7ff;
  color: #5b3cc4;
  font-size: 11px;
}
.ocr-line {
  color: #6b7688;
}
.analysis {
  margin: 12px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: #6b7688;
}
.analysis-label {
  background: var(--brand-50);
  color: var(--brand-700);
}
@media (max-width: 780px) {
  .hero,
  .stats,
  .answer-grid {
    grid-template-columns: 1fr;
    display: grid;
  }
  .hero-actions {
    flex-direction: row;
  }
}
</style>
