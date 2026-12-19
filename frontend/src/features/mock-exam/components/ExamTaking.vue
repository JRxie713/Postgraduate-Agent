<script setup>
import { computed, onBeforeUnmount, onMounted, onUnmounted, ref } from 'vue'
import { saveMockAnswer, submitMockExam, uploadSubjective } from '../api'
import { useProtectedImages } from '../protected-images'
import SubmitConfirmDialog from './SubmitConfirmDialog.vue'
import StudyTimer from '../../learning/StudyTimer.vue'

const props = defineProps({
  trackStudy: { type: Boolean, default: true },
  exam: { type: Object, required: true }
})

const emit = defineEmits(['submitted', 'exit'])
const { previews: serverPreviews, load: loadServerImage } = useProtectedImages()

const questions = ref((props.exam.questions || []).map((item) => ({ ...item })))
const answers = ref({})
const activeIndex = ref(0)
const message = ref('')
const dirty = ref({})
const saving = ref({})
const saveErrors = ref({})
const uploading = ref({})
const filePreviews = ref({})
const showConfirm = ref(false)
const submitting = ref(false)
const exiting = ref(false)
const studyStopped = ref(false)
const now = ref(Date.now())

const deadline = Number(props.exam.deadlineEpochMillis || 0)
const textTimers = {}
const saveQueues = new Map()
const keepaliveAnswers = new Map()
let timerId = null
let autoSubmitted = false
let submissionCompleted = false

for (const question of questions.value) {
  if (question.userAnswer) {
    answers.value[question.id] = question.userAnswer
  }
}

const remainingSeconds = computed(() => {
  if (!deadline) return 0
  return Math.max(0, Math.floor((deadline - now.value) / 1000))
})

const remainingText = computed(() => {
  const total = remainingSeconds.value
  const hours = Math.floor(total / 3600)
  const minutes = Math.floor((total % 3600) / 60)
  const seconds = total % 60
  return hours > 0
    ? `${pad2(hours)}:${pad2(minutes)}:${pad2(seconds)}`
    : `${pad2(minutes)}:${pad2(seconds)}`
})

const controlsLocked = computed(() =>
  submitting.value || exiting.value || Object.values(uploading.value).some(Boolean)
)

const answeredCount = computed(() =>
  questions.value.filter((question) => isAnswered(question.id)).length
)

const progressPercent = computed(() =>
  questions.value.length === 0
    ? 0
    : Math.round((answeredCount.value * 100) / questions.value.length)
)

function pad2(value) {
  return String(value).padStart(2, '0')
}

function durationText(exam) {
  const seconds = Number(exam.durationSeconds || 0)
  return seconds > 0 && seconds < 60 ? `${seconds} 秒` : `${exam.durationMinutes} 分钟`
}

function typeText(type) {
  return {
    SINGLE: '单选题',
    MULTIPLE: '多选题',
    JUDGE: '判断题',
    SUBJECTIVE: '主观题'
  }[type] || type
}

function optionsOf(question) {
  if (question.options && question.options.length > 0) {
    return question.options
  }
  if (question.qType === 'JUDGE') {
    return [
      { key: 'T', text: '正确' },
      { key: 'F', text: '错误' }
    ]
  }
  return []
}

function isAnswered(id) {
  const value = answers.value[id]
  return value != null && String(value).trim() !== ''
}

function saveState(question) {
  if (saving.value[question.id]) return '保存中…'
  if (uploading.value[question.id]) return '识别中…'
  if (saveErrors.value[question.id]) return '保存失败'
  if (dirty.value[question.id]) return '待保存'
  return isAnswered(question.id) ? '已保存' : '未作答'
}

function isSelected(question, key) {
  const value = answers.value[question.id] || ''
  if (question.qType === 'MULTIPLE') {
    return value.split(',').includes(key)
  }
  return value === key
}

function markDirty(question) {
  dirty.value[question.id] = true
  saveErrors.value[question.id] = ''
  keepaliveAnswers.delete(question.id)
}

async function chooseOption(question, key) {
  if (controlsLocked.value) return
  if (question.qType === 'MULTIPLE') {
    const selected = new Set((answers.value[question.id] || '').split(',').filter(Boolean))
    if (selected.has(key)) {
      selected.delete(key)
    } else {
      selected.add(key)
    }
    answers.value[question.id] = Array.from(selected).sort().join(',')
  } else {
    answers.value[question.id] = key
  }
  await persist(question)
}

function onTextInput(question, event) {
  if (controlsLocked.value) return
  answers.value[question.id] = event.target.value
  markDirty(question)
  if (textTimers[question.id]) {
    clearTimeout(textTimers[question.id])
  }
  textTimers[question.id] = setTimeout(() => {
    delete textTimers[question.id]
    persist(question)
  }, 800)
}

async function saveCurrentAnswer(question) {
  const id = question.id
  if (!dirty.value[id]) return true
  const snapshot = answers.value[id] || ''
  saving.value[id] = true
  saveErrors.value[id] = ''
  try {
    const res = await saveMockAnswer(props.exam.examId, id, snapshot)
    if (res.code !== 200) {
      if ((answers.value[id] || '') === snapshot) {
        saveErrors.value[id] = res.message || '自动保存失败'
        if (!controlsLocked.value) {
          message.value = saveErrors.value[id]
        }
      }
      return false
    }
    dirty.value[id] = (answers.value[id] || '') !== snapshot
    return true
  } catch {
    if ((answers.value[id] || '') === snapshot) {
      saveErrors.value[id] = '自动保存失败，请稍后重试'
      if (!controlsLocked.value) {
        message.value = saveErrors.value[id]
      }
    }
    return false
  } finally {
    saving.value[id] = false
  }
}

function persist(question) {
  const id = question.id
  markDirty(question)
  const previous = saveQueues.get(id) || Promise.resolve(true)
  const task = previous.then(() => saveCurrentAnswer(question))
  saveQueues.set(id, task)
  return task.finally(() => {
    if (saveQueues.get(id) === task) {
      saveQueues.delete(id)
    }
  })
}

function clearTextTimers() {
  for (const key of Object.keys(textTimers)) {
    clearTimeout(textTimers[key])
    delete textTimers[key]
  }
}

async function flushAnswers() {
  clearTextTimers()
  const pending = questions.value.map((question) => {
    if (dirty.value[question.id]) return persist(question)
    return saveQueues.get(question.id)
  }).filter(Boolean)
  const results = await Promise.all(pending)
  return results.every(Boolean) && questions.value.every((question) => !dirty.value[question.id])
}

async function onFileChange(question, event) {
  if (controlsLocked.value) return
  const file = event.target.files && event.target.files[0]
  if (!file) return
  if (!file.type.startsWith('image/')) {
    message.value = '主观题仅支持上传图片文件'
    event.target.value = ''
    return
  }
  uploading.value[question.id] = true
  message.value = ''
  try {
    const res = await uploadSubjective(props.exam.examId, {
      questionId: question.id,
      text: answers.value[question.id] || '',
      file
    })
    if (res.code === 200) {
      const data = res.data || {}
      if (data.answerText) {
        answers.value[question.id] = data.answerText
      }
      if (data.imageUrl) {
        question.imageUrl = data.imageUrl
      }
      question.ocrApplied = Boolean(data.ocrApplied)
      if (filePreviews.value[question.id]) {
        URL.revokeObjectURL(filePreviews.value[question.id])
      }
      filePreviews.value[question.id] = URL.createObjectURL(file)
      if (!data.ocrApplied && !data.ocrText) {
        message.value = '图片已保存，但未启用 OCR；建议补充文字答案以便评分。'
      }
    } else {
      message.value = res.message || '图片上传失败'
    }
  } finally {
    uploading.value[question.id] = false
    event.target.value = ''
  }
}

function scrollToQuestion(index) {
  activeIndex.value = index
  const target = questions.value[index]
  const element = document.getElementById(`mock-q-${target.id}`)
  if (element) {
    element.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

function requestSubmit() {
  if (controlsLocked.value) return
  showConfirm.value = true
}

async function doSubmit(auto = false) {
  if (submitting.value || exiting.value) return
  submitting.value = true
  studyStopped.value = true
  if (auto) {
    showConfirm.value = false
    message.value = '考试时间已到，正在保存并自动交卷…'
  }
  const saved = await flushAnswers()
  if (!auto && !saved) {
    message.value = '部分答案保存失败，本次未交卷；请继续作答或重试交卷'
    showConfirm.value = false
    studyStopped.value = false
    submitting.value = false
    return
  }
  if (auto && !saved) {
    message.value = '考试时间已到，部分答案未保存，将按后端已保存答案交卷…'
  }
  try {
    const res = await submitMockExam(props.exam.examId)
    if (res.code === 200) {
      submissionCompleted = true
      showConfirm.value = false
      emit('submitted', props.exam.examId)
    } else {
      message.value = res.message || '交卷失败，请重试'
      studyStopped.value = false
      showConfirm.value = false
    }
  } finally {
    submitting.value = false
  }
}

async function exitExam() {
  if (controlsLocked.value) return
  exiting.value = true
  message.value = '正在保存答案…'
  await flushAnswers()
  emit('exit')
}

function keepaliveDirtyAnswers() {
  clearTextTimers()
  if (submissionCompleted) return
  for (const question of questions.value) {
    const id = question.id
    if (!dirty.value[id]) continue
    const snapshot = answers.value[id] || ''
    if (keepaliveAnswers.get(id) === snapshot) continue
    keepaliveAnswers.set(id, snapshot)
    saveMockAnswer(props.exam.examId, id, snapshot, true).then((res) => {
      if (res.code === 200 && (answers.value[id] || '') === snapshot) {
        dirty.value[id] = false
        saveErrors.value[id] = ''
      }
    }).catch(() => {})
  }
}

onMounted(() => {
  for (const question of questions.value) {
    if (question.imageUrl) {
      loadServerImage(question.id, question.imageUrl)
    }
  }
  window.addEventListener('pagehide', keepaliveDirtyAnswers)
  timerId = setInterval(() => {
    now.value = Date.now()
    if (remainingSeconds.value <= 0 && !autoSubmitted && !controlsLocked.value) {
      autoSubmitted = true
      doSubmit(true)
    }
  }, 1000)
})

onBeforeUnmount(() => {
  keepaliveDirtyAnswers()
})

onUnmounted(() => {
  window.removeEventListener('pagehide', keepaliveDirtyAnswers)
  if (timerId) {
    clearInterval(timerId)
  }
  clearTextTimers()
  for (const url of Object.values(filePreviews.value)) {
    URL.revokeObjectURL(url)
  }
})
</script>

<template>
  <section class="taking">
    <StudyTimer
      v-if="trackStudy"
      source="MOCK"
      :business-id="exam.examId"
      :subject="exam.examSubject || '综合'"
      automatic
      silent
      :stop="studyStopped"
    />
    <div class="exam-bar">
      <div>
        <h2>{{ exam.paperName }}</h2>
        <p>{{ exam.examSubject || '综合' }} · {{ durationText(exam) }} · 满分 {{ exam.totalScore }} 分</p>
      </div>
      <div :class="['countdown', { danger: remainingSeconds <= 300 }]">
        <span class="label">剩余时间</span>
        <strong>{{ remainingText }}</strong>
      </div>
    </div>

    <p v-if="message" class="message">{{ message }}</p>

    <div class="layout">
      <div class="questions">
        <article
          v-for="(question, index) in questions"
          :id="`mock-q-${question.id}`"
          :key="question.id"
          :class="['question-card', { active: activeIndex === index }]"
          @click="activeIndex = index"
        >
          <header>
            <span class="no">{{ question.questionNo }}</span>
            <span class="type">{{ typeText(question.qType) }}</span>
            <span class="score">{{ question.score }} 分</span>
            <span class="save-state">{{ saveState(question) }}</span>
          </header>
          <p class="stem">{{ question.questionText }}</p>

          <div v-if="question.qType !== 'SUBJECTIVE'" class="options">
            <button
              v-for="option in optionsOf(question)"
              :key="option.key"
              :class="['option', { selected: isSelected(question, option.key) }]"
              type="button"
              :disabled="controlsLocked"
              @click.stop="chooseOption(question, option.key)"
            >
              <span class="opt-key">{{ option.key }}</span>
              <span class="opt-text">{{ option.text }}</span>
            </button>
          </div>

          <div v-else class="subjective">
            <textarea
              :value="answers[question.id] || ''"
              rows="5"
              placeholder="请输入作答，系统会自动保存；也可以上传作答图片，由后端 OCR 后参与评分。"
              :disabled="controlsLocked"
              @input="onTextInput(question, $event)"
            ></textarea>
            <div class="upload-row">
              <label class="upload">
                <input
                  type="file"
                  accept="image/*"
                  :disabled="controlsLocked"
                  @change="onFileChange(question, $event)"
                />
                <span>{{ uploading[question.id] ? '上传识别中…' : '上传作答图片' }}</span>
              </label>
              <span v-if="question.imageUrl || filePreviews[question.id]" class="uploaded">已上传图片</span>
              <span v-if="question.ocrApplied" class="ocr-tip">已识别图片文字，可继续编辑</span>
            </div>
            <img
              v-if="filePreviews[question.id] || serverPreviews[question.id]"
              class="preview"
              :src="filePreviews[question.id] || serverPreviews[question.id]"
              alt="作答图片预览"
            />
          </div>
        </article>
      </div>

      <aside class="navigator">
        <h3>答题卡</h3>
        <div class="progress-line">
          <span>已答 {{ answeredCount }} / {{ questions.length }}</span>
          <strong>{{ progressPercent }}%</strong>
        </div>
        <div class="progress"><div :style="{ width: progressPercent + '%' }"></div></div>
        <div class="number-grid">
          <button
            v-for="(question, index) in questions"
            :key="question.id"
            :class="['num', { answered: isAnswered(question.id), current: activeIndex === index }]"
            type="button"
            @click="scrollToQuestion(index)"
          >{{ question.questionNo }}</button>
        </div>
        <div class="legend">
          <span><i class="dot answered"></i>已答</span>
          <span><i class="dot"></i>未答</span>
        </div>
        <button class="submit" type="button" :disabled="controlsLocked" @click="requestSubmit">
          {{ submitting ? '交卷中…' : '交卷' }}
        </button>
        <button class="ghost" type="button" :disabled="controlsLocked" @click="exitExam">
          {{ exiting ? '正在保存并退出…' : '退出（保留记录）' }}
        </button>
      </aside>
    </div>

    <SubmitConfirmDialog
      :show="showConfirm"
      :answered="answeredCount"
      :total="questions.length"
      :submitting="submitting"
      @confirm="doSubmit"
      @cancel="showConfirm = false"
    />
  </section>
</template>

<style scoped>
.taking {
  max-width: 1100px;
  margin: 0 auto;
}
.exam-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 18px 20px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
}
.exam-bar h2 {
  margin: 0 0 6px;
  font-size: 18px;
  color: var(--color-text);
}
.exam-bar p {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
.countdown {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  padding: 8px 16px;
  border-radius: 10px;
  background: var(--brand-50);
  color: var(--brand-700);
  min-width: 120px;
}
.countdown.danger {
  background: #fef3f2;
  color: #b42318;
}
.countdown .label {
  font-size: 11px;
}
.countdown strong {
  font-size: 22px;
  letter-spacing: 1px;
}
.message {
  margin: 14px 0 0;
  padding: 10px 12px;
  border-radius: 9px;
  background: #fff7e8;
  border: 1px solid #f5d9a8;
  font-size: 13px;
  color: #8a5a00;
}
.layout {
  display: grid;
  grid-template-columns: 1fr 240px;
  gap: 18px;
  margin-top: 16px;
  align-items: start;
}
.questions {
  display: grid;
  gap: 14px;
}
.question-card {
  padding: 18px 20px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
  scroll-margin-top: 16px;
}
.question-card.active {
  border-color: #b9cff7;
  box-shadow: 0 0 0 2px var(--brand-50);
}
.question-card header {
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
.score {
  font-size: 12px;
  color: var(--color-text-muted);
}
.save-state {
  margin-left: auto;
  font-size: 12px;
  color: var(--color-text-faint);
}
.stem {
  margin: 12px 0 14px;
  font-size: 14px;
  line-height: 1.8;
  color: var(--color-text);
  white-space: pre-wrap;
}
.options {
  display: grid;
  gap: 8px;
}
.option {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--color-line-strong);
  border-radius: 10px;
  background: #fbfcfe;
  text-align: left;
  font-size: 13px;
  color: var(--color-text-body);
  cursor: pointer;
}
.option.selected {
  border-color: var(--color-primary);
  background: var(--brand-50);
  color: var(--brand-700);
}
.opt-key {
  font-weight: 600;
  min-width: 16px;
}
.opt-text {
  line-height: 1.6;
}
.subjective textarea {
  width: 100%;
  box-sizing: border-box;
  padding: 12px;
  border: 1px solid var(--color-line-strong);
  border-radius: 10px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--color-text);
  resize: vertical;
  font-family: inherit;
}
.upload-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 10px;
}
.upload {
  display: inline-flex;
  align-items: center;
  padding: 7px 14px;
  border: 1px dashed #b9cff7;
  border-radius: 999px;
  background: #f7faff;
  color: var(--brand-700);
  font-size: 12px;
  cursor: pointer;
}
.upload input {
  display: none;
}
.uploaded,
.ocr-tip {
  font-size: 12px;
  color: #067647;
}
.ocr-tip {
  color: var(--color-primary);
}
.preview {
  margin-top: 10px;
  max-width: 220px;
  max-height: 160px;
  border: 1px solid var(--color-line);
  border-radius: 10px;
}
.navigator {
  position: sticky;
  top: 16px;
  padding: 18px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
}
.navigator h3 {
  margin: 0 0 12px;
  font-size: 15px;
  color: var(--color-text);
}
.progress-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: var(--color-text-muted);
}
.progress-line strong {
  color: var(--color-primary);
}
.progress {
  height: 6px;
  margin: 8px 0 14px;
  border-radius: 999px;
  background: var(--color-surface-sub);
  overflow: hidden;
}
.progress div {
  height: 100%;
  background: linear-gradient(90deg, var(--color-primary), var(--color-primary));
  transition: width 0.25s ease;
}
.number-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 8px;
}
.num {
  padding: 7px 0;
  border: 1px solid var(--color-line-strong);
  border-radius: 8px;
  background: #ffffff;
  color: var(--color-text-body);
  font-size: 12px;
  cursor: pointer;
}
.num.answered {
  border-color: #b7e3c8;
  background: #ecfdf3;
  color: #067647;
}
.num.current {
  border-color: var(--color-primary);
  background: var(--brand-50);
  color: var(--brand-700);
}
.legend {
  display: flex;
  gap: 14px;
  margin: 14px 0;
  font-size: 11px;
  color: var(--color-text-muted);
}
.legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.dot {
  width: 10px;
  height: 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: 3px;
  background: #ffffff;
}
.dot.answered {
  border-color: #b7e3c8;
  background: #ecfdf3;
}
.submit,
.ghost {
  width: 100%;
  padding: 10px 0;
  border-radius: 9px;
  font-size: 13px;
  cursor: pointer;
}
.submit {
  border: none;
  background: var(--color-primary);
  color: #ffffff;
  margin-bottom: 8px;
}
.ghost {
  border: 1px solid var(--color-line-strong);
  background: #ffffff;
  color: var(--color-text-body);
}
@media (max-width: 900px) {
  .layout {
    grid-template-columns: 1fr;
  }
  .navigator {
    position: static;
  }
}
</style>
