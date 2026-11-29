<script setup>
import { onMounted, ref } from 'vue'
import { listMockPapers, startMockExam } from '../api'

const emit = defineEmits(['start'])

const papers = ref([])
const loading = ref(false)
const starting = ref(false)
const message = ref('')

async function loadPapers() {
  loading.value = true
  message.value = ''
  const res = await listMockPapers()
  if (res.code === 200) {
    papers.value = res.data || []
  } else {
    message.value = res.message || '加载试卷失败'
  }
  loading.value = false
}

async function start(paper) {
  if (starting.value) return
  starting.value = true
  message.value = ''
  try {
    const res = await startMockExam(paper.id)
    if (res.code === 200) {
      emit('start', res.data)
    } else {
      message.value = res.message || '开始考试失败'
    }
  } finally {
    starting.value = false
  }
}

onMounted(loadPapers)
</script>

<template>
  <section class="paper-list">
    <p v-if="message" class="message">{{ message }}</p>
    <p v-if="loading" class="empty">正在加载试卷…</p>
    <p v-else-if="papers.length === 0" class="empty">暂无可用试卷，请先在数据库中执行 03-mock-exam.sql 演示数据脚本。</p>

    <div v-else class="cards">
      <article v-for="paper in papers" :key="paper.id" class="paper-card">
        <div class="card-top">
          <span class="subject">{{ paper.examSubject || '综合' }}</span>
          <span class="total">{{ paper.totalScore }} 分</span>
        </div>
        <h2>{{ paper.paperName }}</h2>
        <p class="desc">{{ paper.description || '限时独立模考，交卷后查看成绩报告。' }}</p>
        <div class="meta">
          <span>{{ paper.durationMinutes }} 分钟</span>
          <span>{{ paper.questionCount }} 题</span>
        </div>
        <button class="start" type="button" :disabled="starting" @click="start(paper)">
          {{ starting ? '正在生成考试…' : '开始模考' }}
        </button>
      </article>
    </div>
  </section>
</template>

<style scoped>
.paper-list {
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
  border: 1px dashed #dde4ee;
  border-radius: 12px;
  font-size: 13px;
  color: #7a869a;
}
.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
  gap: 16px;
}
.paper-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 20px;
  background: #ffffff;
  border: 1px solid #e8edf5;
  border-radius: 14px;
}
.card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.subject {
  padding: 2px 10px;
  border-radius: 999px;
  background: #e8f0ff;
  color: #1c4fb8;
  font-size: 12px;
}
.total {
  font-size: 13px;
  color: #2f6fe4;
  font-weight: 600;
}
h2 {
  margin: 0;
  font-size: 17px;
  line-height: 1.5;
}
.desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: #7a869a;
  min-height: 44px;
}
.meta {
  display: flex;
  gap: 14px;
  font-size: 12px;
  color: #46526b;
}
.start {
  margin-top: 6px;
  padding: 10px 16px;
  border: none;
  border-radius: 9px;
  background: #2f6fe4;
  color: #ffffff;
  font-size: 14px;
  cursor: pointer;
}
.start:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
</style>
