<script setup>
import { onMounted, ref } from 'vue'
import { getMockHistory } from '../api'

const emit = defineEmits(['open', 'resume'])

const items = ref([])
const loading = ref(false)
const message = ref('')

async function loadHistory() {
  loading.value = true
  message.value = ''
  const res = await getMockHistory()
  if (res.code === 200) {
    items.value = res.data || []
  } else {
    message.value = res.message || '加载历史记录失败'
  }
  loading.value = false
}

function statusText(status) {
  if (status === 'SUBMITTED') return '已交卷'
  if (status === 'SUBMITTING') return '评分中'
  return '进行中'
}

function open(item) {
  if (item.examStatus === 'SUBMITTED') {
    emit('open', item.examId)
  } else if (item.examStatus === 'ONGOING') {
    emit('resume', item.paperId)
  }
}

function scoreText(value) {
  if (value == null) return '—'
  return Number.isInteger(value) ? String(value) : value.toFixed(1)
}

onMounted(loadHistory)
</script>

<template>
  <section class="history">
    <p v-if="message" class="message">{{ message }}</p>
    <p v-if="loading" class="empty">正在加载历史记录…</p>
    <p v-else-if="items.length === 0" class="empty">还没有模考记录，先去完成一套试卷吧。</p>

    <div v-else class="list">
      <article
        v-for="item in items"
        :key="item.examId"
        :class="['record', { clickable: ['SUBMITTED', 'ONGOING'].includes(item.examStatus) }]"
        @click="open(item)"
      >
        <div class="record-main">
          <h3>{{ item.paperName }}</h3>
          <p>{{ item.examSubject || '综合' }} · 开考 {{ item.startTime || '—' }}</p>
          <p v-if="item.submitTime" class="submit-time">交卷 {{ item.submitTime }}</p>
        </div>
        <div class="breakdown">
          <span>客观题 {{ scoreText(item.objectiveScore) }}</span>
          <span>主观题 {{ scoreText(item.subjectiveScore) }}</span>
        </div>
        <div class="record-right">
          <p class="score">
            {{ scoreText(item.score) }}<em>/{{ scoreText(item.totalScore) }}</em>
          </p>
          <span :class="['status', item.examStatus === 'SUBMITTED' ? 'done' : 'ongoing']">
            {{ statusText(item.examStatus) }}
          </span>
          <span v-if="item.examStatus === 'SUBMITTED'" class="view">查看报告</span>
          <span v-else-if="item.examStatus === 'ONGOING'" class="view">继续考试 / 去结算</span>
          <span v-else class="view muted">评分中，暂不可查看</span>
        </div>
      </article>
    </div>
  </section>
</template>

<style scoped>
.history {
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
.list {
  display: grid;
  gap: 12px;
}
.record {
  display: grid;
  grid-template-columns: 1fr auto auto;
  gap: 18px;
  align-items: center;
  padding: 18px 20px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
}
.record.clickable {
  cursor: pointer;
}
.record.clickable:hover {
  border-color: #b9cff7;
  box-shadow: 0 0 0 2px var(--brand-50);
}
.record h3 {
  margin: 0 0 6px;
  font-size: 16px;
  color: var(--color-text);
}
.record p {
  margin: 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
.submit-time {
  margin-top: 2px;
}
.breakdown {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--color-text-body);
}
.record-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  min-width: 110px;
}
.score {
  margin: 0;
  font-size: 22px;
  font-weight: 600;
  color: var(--color-primary);
}
.score em {
  font-style: normal;
  font-size: 12px;
  color: var(--color-text-muted);
}
.status {
  padding: 1px 9px;
  border-radius: 999px;
  font-size: 11px;
}
.status.done {
  background: #ecfdf3;
  color: #067647;
}
.status.ongoing {
  background: #fff7e8;
  color: #8a5a00;
}
.view {
  font-size: 12px;
  color: var(--color-primary);
}
.view.muted {
  color: var(--color-text-faint);
}
@media (max-width: 720px) {
  .record {
    grid-template-columns: 1fr;
  }
  .record-right {
    align-items: flex-start;
  }
}
</style>
