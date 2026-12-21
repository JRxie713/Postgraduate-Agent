<script setup>
import { computed, onMounted, ref } from 'vue'
import {
  createAdminPaper,
  deleteAdminPaper,
  getAdminPaper,
  listAdminPapers,
  parseAdminPaperFile,
  publishAdminPaper,
  unpublishAdminPaper,
  updateAdminPaper
} from '../api'

const TYPE_OPTIONS = [
  { value: 'SINGLE', label: '单选题' },
  { value: 'MULTIPLE', label: '多选题' },
  { value: 'JUDGE', label: '判断题' },
  { value: 'SUBJECTIVE', label: '主观题' }
]
const STATUS_TEXT = { DRAFT: '草稿', ENABLED: '已发布', DISABLED: '已下架' }

const papers = ref([])
const loading = ref(false)
const message = ref('')
const keyword = ref('')
const subjectFilter = ref('')
const statusFilter = ref('')
const busyId = ref(null)

const mode = ref('list')
const editingId = ref(null)
const saving = ref(false)
const importing = ref(false)
const importWarnings = ref([])
const fileInput = ref(null)
const lockedExamCount = ref(0)
const form = ref(emptyForm())

const locked = computed(() => lockedExamCount.value > 0)
const subjects = computed(() => [...new Set(papers.value.map(item => item.examSubject).filter(Boolean))])
const filtered = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return papers.value.filter(item => {
    const okSubject = !subjectFilter.value || item.examSubject === subjectFilter.value
    const okStatus = !statusFilter.value || item.status === statusFilter.value
    const okTerm = !term || `${item.paperName} ${item.description || ''}`.toLowerCase().includes(term)
    return okSubject && okStatus && okTerm
  })
})
const counts = computed(() => ({
  total: papers.value.length,
  enabled: papers.value.filter(item => item.status === 'ENABLED').length,
  draft: papers.value.filter(item => item.status === 'DRAFT').length,
  disabled: papers.value.filter(item => item.status === 'DISABLED').length
}))
const draftTotal = computed(() => form.value.questions.reduce((sum, item) => sum + (Number(item.score) || 0), 0))

function emptyForm() {
  return {
    paperName: '',
    examSubject: '',
    durationValue: 60,
    durationUnit: 'MINUTE',
    description: '',
    questions: []
  }
}

function newQuestion(qType = 'SINGLE') {
  const question = {
    qType,
    questionText: '',
    options: [],
    referenceAnswer: '',
    keywords: '',
    score: 10,
    analysis: ''
  }
  if (qType === 'SINGLE' || qType === 'MULTIPLE') {
    question.options = [
      { key: 'A', text: '' },
      { key: 'B', text: '' }
    ]
  }
  if (qType === 'JUDGE') {
    question.referenceAnswer = 'T'
  }
  return question
}

function relabel(options) {
  options.forEach((option, index) => {
    option.key = String.fromCharCode(65 + index)
  })
}

function durationText(paper) {
  const seconds = Number(paper.durationSeconds || 0)
  return seconds > 0 ? `${seconds} 秒` : `${paper.durationMinutes} 分钟`
}

async function load() {
  loading.value = true
  const res = await listAdminPapers()
  if (res.code === 200) {
    papers.value = res.data || []
  } else {
    message.value = res.message || '加载试卷失败'
  }
  loading.value = false
}

function toEditableQuestion(item) {
  return {
    qType: item.qType || 'SINGLE',
    questionText: item.questionText || '',
    options: (item.options || []).map(option => ({ key: option.key, text: option.text })),
    referenceAnswer: item.referenceAnswer || '',
    keywords: item.keywords || '',
    score: item.score == null ? 10 : item.score,
    analysis: item.analysis || ''
  }
}

function applyDetail(detail) {
  const seconds = Number(detail.durationSeconds || 0)
  editingId.value = detail.id
  lockedExamCount.value = detail.examCount || 0
  form.value = {
    paperName: detail.paperName || '',
    examSubject: detail.examSubject || '',
    durationValue: seconds > 0 ? seconds : (detail.durationMinutes || 60),
    durationUnit: seconds > 0 ? 'SECOND' : 'MINUTE',
    description: detail.description || '',
    questions: (detail.questions || []).map(toEditableQuestion)
  }
}

function openCreate() {
  editingId.value = null
  lockedExamCount.value = 0
  importWarnings.value = []
  form.value = emptyForm()
  message.value = ''
  mode.value = 'edit'
}

async function openEdit(paper) {
  const res = await getAdminPaper(paper.id)
  if (res.code === 200 && res.data) {
    applyDetail(res.data)
    importWarnings.value = []
    message.value = ''
    mode.value = 'edit'
  } else {
    message.value = res.message || '加载试卷详情失败'
  }
}

function backToList() {
  mode.value = 'list'
  message.value = ''
}

function addQuestion() {
  form.value.questions.push(newQuestion())
}

function removeQuestion(index) {
  form.value.questions.splice(index, 1)
}

function onTypeChange(question, value) {
  question.qType = value
  question.referenceAnswer = ''
  question.keywords = ''
  if (value === 'JUDGE') {
    question.options = []
    question.referenceAnswer = 'T'
  } else if (value === 'SUBJECTIVE') {
    question.options = []
  } else {
    question.options = [
      { key: 'A', text: '' },
      { key: 'B', text: '' }
    ]
  }
}

function addOption(question) {
  question.options.push({ key: '', text: '' })
  relabel(question.options)
}

function removeOption(question, index) {
  if (question.options.length <= 2) return
  question.options.splice(index, 1)
  relabel(question.options)
}

function answerLabel(qType) {
  if (qType === 'SUBJECTIVE') return '参考答案'
  if (qType === 'MULTIPLE') return '参考答案（多个选项用英文逗号分隔，如 B,D）'
  if (qType === 'JUDGE') return '参考答案'
  return '参考答案（如 A）'
}

function toPayloadQuestion(question) {
  return {
    qType: question.qType,
    questionText: question.questionText,
    options: question.qType === 'SINGLE' || question.qType === 'MULTIPLE'
      ? question.options.map(option => ({ key: option.key, text: option.text }))
      : [],
    referenceAnswer: question.referenceAnswer,
    keywords: question.keywords,
    score: Number(question.score) || 0,
    analysis: question.analysis
  }
}

async function handleFile(event) {
  const file = event.target.files && event.target.files[0]
  event.target.value = ''
  if (!file) return
  if (locked.value) {
    message.value = '该试卷已有模考记录，题目不可修改，无法导入'
    return
  }
  if (form.value.questions.length && !window.confirm('导入会用文件内容替换当前已填写的题目，是否继续？')) {
    return
  }
  importing.value = true
  message.value = ''
  importWarnings.value = []
  const res = await parseAdminPaperFile(file)
  importing.value = false
  if (res.code !== 200 || !res.data) {
    message.value = res.message || '文件识别失败'
    return
  }
  const data = res.data
  form.value.paperName = data.paperName || form.value.paperName
  form.value.examSubject = data.examSubject || form.value.examSubject
  form.value.durationValue = data.durationMinutes || form.value.durationValue
  form.value.durationUnit = 'MINUTE'
  form.value.description = data.description || form.value.description
  form.value.questions = (data.questions || []).map(toEditableQuestion)
  importWarnings.value = data.warnings || []
  message.value = `已识别 ${form.value.questions.length} 道题（来源：${data.source === 'AI' ? 'AI 识别' : '本地规则解析'}），请核对后保存`
}

async function save() {
  if (saving.value) return
  if (!form.value.paperName.trim()) {
    message.value = '请填写试卷名称'
    return
  }
  if (!locked.value && form.value.questions.length === 0) {
    message.value = '请至少添加 1 道题目'
    return
  }
  saving.value = true
  message.value = ''
  try {
    const durationValue = Number(form.value.durationValue) || 0
    const bySecond = form.value.durationUnit === 'SECOND'
    const payload = {
      paperName: form.value.paperName.trim(),
      examSubject: form.value.examSubject.trim(),
      durationMinutes: bySecond ? Math.ceil(durationValue / 60) : durationValue,
      durationSeconds: bySecond ? durationValue : null,
      description: form.value.description.trim(),
      questions: locked.value ? null : form.value.questions.map(toPayloadQuestion)
    }
    const res = editingId.value
      ? await updateAdminPaper(editingId.value, payload)
      : await createAdminPaper(payload)
    if (res.code === 200 && res.data) {
      applyDetail(res.data)
      message.value = '已保存'
      await load()
    } else {
      message.value = res.message || '保存失败'
    }
  } finally {
    saving.value = false
  }
}

async function publish(paper) {
  if (busyId.value) return
  busyId.value = paper.id
  message.value = ''
  const res = await publishAdminPaper(paper.id)
  if (res.code === 200) {
    message.value = `「${paper.paperName}」已发布，学生端可以开考`
    await load()
  } else {
    message.value = res.message || '发布失败'
  }
  busyId.value = null
}

async function unpublish(paper) {
  if (busyId.value) return
  if (!window.confirm(`确定下架「${paper.paperName}」？下架后学生端不可再开考，已交卷的成绩不受影响。`)) return
  busyId.value = paper.id
  message.value = ''
  const res = await unpublishAdminPaper(paper.id)
  if (res.code === 200) {
    message.value = `「${paper.paperName}」已下架`
    await load()
  } else {
    message.value = res.message || '下架失败'
  }
  busyId.value = null
}

async function remove(paper) {
  if (busyId.value) return
  if (!window.confirm(`确定删除「${paper.paperName}」？删除后题目一并移除，且不可恢复。`)) return
  busyId.value = paper.id
  message.value = ''
  let res = await deleteAdminPaper(paper.id)
  if (res.code !== 200 && String(res.message || '').includes('force=true')) {
    const confirmed = window.confirm(
      `「${paper.paperName}」已有 ${paper.examCount} 条模考记录。\n删除会同时清除这些作答与成绩，且不可恢复，确定继续？`
    )
    if (confirmed) {
      res = await deleteAdminPaper(paper.id, true)
    } else {
      busyId.value = null
      return
    }
  }
  if (res.code === 200) {
    message.value = `「${paper.paperName}」已删除`
    await load()
  } else {
    message.value = res.message || '删除失败'
  }
  busyId.value = null
}

onMounted(load)
</script>

<template>
  <section class="paper-manage">
    <template v-if="mode === 'list'">
      <div class="toolbar">
        <input v-model="keyword" class="search" type="search" placeholder="搜索试卷名称或说明" aria-label="搜索试卷">
        <select v-model="subjectFilter" class="filter" aria-label="按科目筛选">
          <option value="">全部科目</option>
          <option v-for="item in subjects" :key="item" :value="item">{{ item }}</option>
        </select>
        <select v-model="statusFilter" class="filter" aria-label="按状态筛选">
          <option value="">全部状态</option>
          <option value="ENABLED">已发布</option>
          <option value="DRAFT">草稿</option>
          <option value="DISABLED">已下架</option>
        </select>
        <button class="primary" type="button" @click="openCreate">新建试卷</button>
      </div>

      <p v-if="message" class="message">{{ message }}</p>
      <p class="result-count">
        共 {{ counts.total }} 套 · 已发布 {{ counts.enabled }} · 草稿 {{ counts.draft }} · 已下架 {{ counts.disabled }}
      </p>

      <p v-if="loading" class="empty">正在加载试卷…</p>
      <p v-else-if="papers.length === 0" class="empty">还没有任何试卷，点击「新建试卷」开始组卷。</p>
      <p v-else-if="filtered.length === 0" class="empty">没有符合条件的试卷，请更换关键词、科目或状态。</p>

      <div v-else class="table-wrap">
        <table class="paper-table">
          <thead>
            <tr>
              <th>试卷</th>
              <th>科目</th>
              <th>题量</th>
              <th>总分</th>
              <th>时长</th>
              <th>模考次数</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="paper in filtered" :key="paper.id">
              <td class="cell-name">
                <strong>{{ paper.paperName }}</strong>
                <span class="cell-desc">{{ paper.description || '暂无说明' }}</span>
              </td>
              <td>{{ paper.examSubject || '综合' }}</td>
              <td>{{ paper.questionCount }}</td>
              <td>{{ paper.totalScore }} 分</td>
              <td>{{ durationText(paper) }}</td>
              <td>{{ paper.examCount }}</td>
              <td>
                <span :class="['badge', paper.status.toLowerCase()]">{{ STATUS_TEXT[paper.status] || paper.status }}</span>
              </td>
              <td class="cell-actions">
                <button type="button" @click="openEdit(paper)">编辑</button>
                <button
                  v-if="paper.status !== 'ENABLED'"
                  type="button"
                  class="primary"
                  :disabled="busyId === paper.id"
                  @click="publish(paper)"
                >发布</button>
                <button v-else type="button" :disabled="busyId === paper.id" @click="unpublish(paper)">下架</button>
                <button type="button" class="danger" :disabled="busyId === paper.id" @click="remove(paper)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>

    <template v-else>
      <div class="editor-head">
        <div>
          <p class="eyebrow">{{ editingId ? '编辑试卷' : '新建试卷' }}</p>
          <h2>{{ form.paperName || '未命名试卷' }}</h2>
        </div>
        <div class="editor-actions">
          <button type="button" @click="backToList">返回列表</button>
          <button type="button" class="primary" :disabled="saving" @click="save">
            {{ saving ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>

      <p v-if="message" class="message">{{ message }}</p>

      <div class="import-bar">
        <div class="import-text">
          <strong>批量导入</strong>
          <span>上传 Word(.docx) / PDF / txt 试卷，自动识别题目、选项与答案并填入下方表单，请核对后再保存。</span>
        </div>
        <input ref="fileInput" class="hidden-file" type="file" accept=".docx,.pdf,.txt,.md" @change="handleFile">
        <button type="button" class="primary" :disabled="importing || locked" @click="fileInput.click()">
          {{ importing ? '识别中…' : '上传试卷文件' }}
        </button>
      </div>

      <div v-if="importWarnings.length" class="warnings">
        <p class="warnings-title">识别提示（{{ importWarnings.length }} 条，保存前请逐条核对）</p>
        <ul>
          <li v-for="(item, index) in importWarnings" :key="index">{{ item }}</li>
        </ul>
      </div>

      <section class="panel">
        <h3>基本信息</h3>
        <div class="grid">
          <label class="field span2">
            <span>试卷名称</span>
            <input v-model="form.paperName" type="text" maxlength="200" placeholder="如：2027 考研数学（一）全真模拟卷">
          </label>
          <label class="field">
            <span>考试科目</span>
            <input v-model="form.examSubject" type="text" maxlength="50" placeholder="如：数学">
          </label>
          <label class="field">
            <span>考试时长</span>
            <div class="duration-row">
              <input v-model.number="form.durationValue" type="number" min="1" max="86400">
              <select v-model="form.durationUnit" aria-label="时长单位">
                <option value="MINUTE">分钟</option>
                <option value="SECOND">秒</option>
              </select>
            </div>
          </label>
          <label class="field span2">
            <span>试卷说明</span>
            <textarea v-model="form.description" rows="2" maxlength="500" placeholder="展示在学生端试卷卡片上"></textarea>
          </label>
        </div>
        <p class="hint">总分由各题分值自动汇总，当前合计 {{ draftTotal }} 分。</p>
      </section>

      <p v-if="locked" class="locked">
        该试卷已有 {{ lockedExamCount }} 条模考记录，题目已锁定以保证历史成绩不变；此处仅可修改基本信息，如需改题请下架后新建试卷。
      </p>

      <section class="panel">
        <div class="panel-head">
          <h3>题目（{{ form.questions.length }} 题）</h3>
          <button v-if="!locked" type="button" class="primary" @click="addQuestion">添加题目</button>
        </div>

        <p v-if="form.questions.length === 0" class="empty">还没有题目，点击「添加题目」开始组卷。</p>

        <article v-for="(question, index) in form.questions" :key="index" class="q-card">
          <header class="q-head">
            <span class="q-no">第 {{ index + 1 }} 题</span>
            <select v-model="question.qType" :disabled="locked" aria-label="题型" @change="onTypeChange(question, $event.target.value)">
              <option v-for="item in TYPE_OPTIONS" :key="item.value" :value="item.value">{{ item.label }}</option>
            </select>
            <label class="q-score">
              分值
              <input v-model.number="question.score" type="number" min="0.5" step="0.5" :disabled="locked">
            </label>
            <button v-if="!locked" type="button" class="danger" @click="removeQuestion(index)">删除</button>
          </header>

          <label class="field">
            <span>题干</span>
            <textarea v-model="question.questionText" rows="2" :disabled="locked" placeholder="题目正文"></textarea>
          </label>

          <div v-if="question.qType === 'SINGLE' || question.qType === 'MULTIPLE'" class="options">
            <div v-for="(option, optionIndex) in question.options" :key="optionIndex" class="option-row">
              <span class="option-key">{{ option.key }}</span>
              <input v-model="option.text" type="text" :disabled="locked" placeholder="选项内容">
              <button v-if="!locked" type="button" :disabled="question.options.length <= 2" @click="removeOption(question, optionIndex)">移除</button>
            </div>
            <button v-if="!locked" type="button" @click="addOption(question)">添加选项</button>
          </div>

          <div class="grid">
            <label class="field span2">
              <span>{{ answerLabel(question.qType) }}</span>
              <select v-if="question.qType === 'JUDGE'" v-model="question.referenceAnswer" :disabled="locked">
                <option value="T">正确</option>
                <option value="F">错误</option>
              </select>
              <textarea
                v-else-if="question.qType === 'SUBJECTIVE'"
                v-model="question.referenceAnswer"
                rows="2"
                :disabled="locked"
                placeholder="主观题参考答案"
              ></textarea>
              <input v-else v-model="question.referenceAnswer" type="text" :disabled="locked" placeholder="如 A 或 B,D">
            </label>
            <label v-if="question.qType === 'SUBJECTIVE'" class="field span2">
              <span>评分关键词（英文逗号分隔）</span>
              <input v-model="question.keywords" type="text" :disabled="locked" placeholder="如 洛必达,等价无穷小,1/2">
            </label>
            <label class="field span2">
              <span>解析</span>
              <textarea v-model="question.analysis" rows="2" :disabled="locked" placeholder="交卷报告展示的解题思路"></textarea>
            </label>
          </div>
        </article>
      </section>
    </template>
  </section>
</template>

<style scoped>
.paper-manage {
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
.locked {
  margin: 0 0 16px;
  padding: 10px 12px;
  border-radius: 9px;
  background: #eef4ff;
  border: 1px solid #c9dcff;
  font-size: 13px;
  color: #2d5aa8;
}
.import-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
  padding: 14px 16px;
  background: #f4f8ff;
  border: 1px solid #d6e4ff;
  border-radius: 12px;
}
.import-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 13px;
  line-height: 1.5;
}
.import-text strong {
  font-size: 13px;
}
.import-text span {
  color: var(--color-text-muted);
  font-size: 12px;
}
.import-bar .primary {
  padding: 9px 16px;
  border: none;
  border-radius: 9px;
  background: var(--color-primary);
  color: #ffffff;
  font-size: 13px;
  white-space: nowrap;
  cursor: pointer;
}
.import-bar .primary:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
.hidden-file {
  display: none;
}
.warnings {
  margin-bottom: 16px;
  padding: 12px 16px;
  background: #fff7e8;
  border: 1px solid #f5d9a8;
  border-radius: 10px;
  font-size: 12px;
  line-height: 1.6;
  color: #8a5a00;
}
.warnings-title {
  margin: 0 0 6px;
  font-weight: 600;
}
.warnings ul {
  margin: 0;
  padding-left: 18px;
}
.empty {
  padding: 20px;
  background: #ffffff;
  border: 1px dashed var(--color-line-strong);
  border-radius: 12px;
  font-size: 13px;
  color: var(--color-text-muted);
}
.toolbar {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 150px 130px 120px;
  gap: 12px;
  margin-bottom: 12px;
}
.search,
.filter,
.panel input,
.panel select,
.panel textarea,
.q-head select,
.q-head input {
  box-sizing: border-box;
  width: 100%;
  padding: 9px 11px;
  border: 1px solid #dce4f0;
  border-radius: 9px;
  background: #ffffff;
  color: #25324a;
  font-size: 13px;
  font-family: inherit;
}
.search:focus,
.filter:focus,
.panel input:focus,
.panel select:focus,
.panel textarea:focus {
  outline: 2px solid #c9dcff;
  border-color: var(--color-primary);
}
.panel input:disabled,
.panel select:disabled,
.panel textarea:disabled {
  background: #f5f7fb;
  color: #6b7891;
}
.toolbar .primary,
.editor-actions .primary,
.panel-head .primary,
.cell-actions .primary {
  border: none;
  border-radius: 9px;
  background: var(--color-primary);
  color: #ffffff;
}
.toolbar .primary {
  padding: 9px 14px;
  font-size: 13px;
  cursor: pointer;
}
.result-count {
  margin: 0 0 14px;
  color: var(--color-text-muted);
  font-size: 13px;
}
.table-wrap {
  overflow-x: auto;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
  box-shadow: 0 8px 24px rgba(28, 63, 122, 0.04);
}
.paper-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  min-width: 880px;
}
.paper-table th,
.paper-table td {
  padding: 11px 12px;
  text-align: left;
  border-bottom: 1px solid #edf1f8;
  vertical-align: top;
}
.paper-table th {
  background: #f7f9fd;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-muted);
  white-space: nowrap;
}
.paper-table tbody tr:last-child td {
  border-bottom: none;
}
.cell-name strong {
  display: block;
  font-size: 13px;
  line-height: 1.45;
}
.cell-desc {
  display: block;
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--color-text-muted);
  max-width: 320px;
}
.cell-actions {
  white-space: nowrap;
}
.cell-actions button {
  margin-right: 6px;
  padding: 5px 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: 7px;
  background: #ffffff;
  color: var(--color-text-body);
  font-size: 12px;
  cursor: pointer;
}
.cell-actions button.primary {
  padding: 5px 10px;
}
.cell-actions button.danger {
  color: #c0392b;
  border-color: #f0c4bd;
}
.cell-actions button:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.badge {
  display: inline-block;
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11px;
}
.badge.enabled {
  background: #e8f7ee;
  color: #1d7a45;
}
.badge.draft {
  background: #fff4e2;
  color: #9a6200;
}
.badge.disabled {
  background: #f1f2f6;
  color: #6b7280;
}
.editor-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}
.eyebrow {
  margin: 0 0 6px;
  font-size: 12px;
  letter-spacing: 1px;
  color: var(--color-primary);
}
.editor-head h2 {
  margin: 0;
  font-size: 20px;
}
.editor-actions {
  display: flex;
  gap: 8px;
}
.editor-actions button {
  padding: 9px 16px;
  border: 1px solid var(--color-line-strong);
  border-radius: 9px;
  background: #ffffff;
  color: var(--color-text-body);
  font-size: 13px;
  cursor: pointer;
}
.editor-actions button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
.panel {
  margin-bottom: 16px;
  padding: 16px 18px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
  box-shadow: 0 8px 24px rgba(28, 63, 122, 0.04);
}
.panel h3 {
  margin: 0 0 12px;
  font-size: 14px;
}
.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.panel-head h3 {
  margin: 0;
}
.panel-head .primary {
  padding: 8px 14px;
  font-size: 13px;
  cursor: pointer;
}
.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.span2 {
  grid-column: span 2;
}
.duration-row {
  display: flex;
  gap: 8px;
}
.duration-row input {
  flex: 1;
  min-width: 0;
}
.duration-row select {
  width: 88px;
  flex: none;
}
.hint {
  margin: 12px 0 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
.q-card {
  margin-bottom: 12px;
  padding: 14px;
  border: 1px solid #e5ebf6;
  border-radius: 12px;
  background: #fbfcff;
}
.q-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.q-no {
  font-size: 13px;
  font-weight: 600;
  color: var(--brand-700);
  white-space: nowrap;
}
.q-head select {
  width: 120px;
  flex: none;
}
.q-score {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--color-text-muted);
  white-space: nowrap;
}
.q-score input {
  width: 84px;
}
.q-head button {
  margin-left: auto;
  padding: 6px 12px;
  border: 1px solid var(--color-line-strong);
  border-radius: 7px;
  background: #ffffff;
  font-size: 12px;
  cursor: pointer;
}
.q-head button.danger {
  color: #c0392b;
  border-color: #f0c4bd;
}
.options {
  margin: 10px 0;
  padding: 10px;
  border: 1px dashed #dbe3f0;
  border-radius: 10px;
  background: #ffffff;
}
.option-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.option-key {
  width: 22px;
  text-align: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--brand-700);
}
.option-row button,
.options > button {
  padding: 6px 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: 7px;
  background: #ffffff;
  font-size: 12px;
  white-space: nowrap;
  cursor: pointer;
}
.option-row button:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
@media (max-width: 900px) {
  .toolbar {
    grid-template-columns: 1fr 1fr;
  }
  .grid {
    grid-template-columns: 1fr;
  }
  .span2 {
    grid-column: span 1;
  }
}
</style>
