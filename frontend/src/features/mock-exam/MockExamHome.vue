<script setup>
import { ref } from 'vue'
import PaperList from './components/PaperList.vue'
import ExamTaking from './components/ExamTaking.vue'
import ExamReport from './components/ExamReport.vue'
import ExamHistory from './components/ExamHistory.vue'
defineProps({ trackStudy: { type: Boolean, default: true } })


const view = ref('list')
const currentExam = ref(null)
const reportExamId = ref(null)

function handleStart(exam) {
  currentExam.value = exam
  reportExamId.value = null
  view.value = 'taking'
}

function handleSubmitted(examId) {
  currentExam.value = null
  reportExamId.value = examId
  view.value = 'report'
}

function openReport(examId) {
  reportExamId.value = examId
  view.value = 'report'
}

function backToList() {
  currentExam.value = null
  reportExamId.value = null
  view.value = 'list'
}
</script>

<template>
  <div class="mock-home">
    <header class="mock-header">
      <div>
        <p class="eyebrow">独立模考</p>
        <h1>模考中心</h1>
        <p class="sub">限时作答 · 客观题自动判分 · 主观题 AI 批改</p>
      </div>
      <nav v-if="view === 'list' || view === 'history'" class="tabs">
        <button
          :class="['tab', { active: view === 'list' }]"
          type="button"
          @click="view = 'list'"
        >试卷列表</button>
        <button
          :class="['tab', { active: view === 'history' }]"
          type="button"
          @click="view = 'history'"
        >历史记录</button>
      </nav>
    </header>

    <PaperList v-if="view === 'list'" @start="handleStart" />
    <ExamTaking
      v-else-if="view === 'taking' && currentExam"
      :exam="currentExam"
      :track-study="trackStudy"
      @submitted="handleSubmitted"
      @exit="backToList"
    />
    <ExamReport
      v-else-if="view === 'report' && reportExamId"
      :exam-id="reportExamId"
      @back="backToList"
      @history="view = 'history'"
    />
    <ExamHistory
      v-else-if="view === 'history'"
      @open="openReport"
    />
  </div>
</template>

<style scoped>
.mock-home {
  padding: 24px 28px 56px;
  background: #f4f7fb;
  min-height: 100%;
  color: var(--color-text);
}
.mock-header {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  max-width: 1100px;
  margin: 0 auto 20px;
}
.eyebrow {
  margin: 0 0 6px;
  font-size: 12px;
  letter-spacing: 1px;
  color: var(--color-primary);
}
h1 {
  margin: 0;
  font-size: 22px;
}
.sub {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--color-text-muted);
}
.tabs {
  display: flex;
  gap: 8px;
}
.tab {
  padding: 8px 18px;
  border: 1px solid var(--color-line-strong);
  border-radius: 999px;
  background: #ffffff;
  color: var(--color-text-body);
  font-size: 13px;
  cursor: pointer;
}
.tab.active {
  border-color: var(--color-primary);
  background: var(--brand-50);
  color: var(--brand-700);
}
</style>
