<script setup>
import { computed, onMounted, ref } from 'vue'
import { listMockPapers, startMockExam } from '../api'

const emit = defineEmits(['start'])

const papers = ref([])
const loading = ref(false)
const starting = ref(false)
const message = ref('')
const keyword = ref('')
const subject = ref('')

const subjects = computed(() => [...new Set(papers.value.map(paper => paper.examSubject).filter(Boolean))])
const filteredPapers = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return papers.value.filter(paper => {
    const matchesSubject = !subject.value || paper.examSubject === subject.value
    const matchesKeyword = !term || `${paper.paperName} ${paper.description || ''}`.toLowerCase().includes(term)
    return matchesSubject && matchesKeyword
  })
})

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

    <template v-else>
      <div class="toolbar">
        <input v-model="keyword" class="search" type="search" placeholder="搜索试卷名称或说明" aria-label="搜索试卷">
        <select v-model="subject" class="filter" aria-label="按科目筛选">
          <option value="">全部科目</option>
          <option v-for="item in subjects" :key="item" :value="item">{{ item }}</option>
        </select>
      </div>
      <p class="result-count">共 {{ papers.length }} 套，当前显示 {{ filteredPapers.length }} 套</p>
      <p v-if="filteredPapers.length === 0" class="empty">没有符合条件的试卷，请更换关键词或科目。</p>

      <div v-else class="cards">
        <article v-for="paper in filteredPapers" :key="paper.id" class="paper-card">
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
    </template>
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
.toolbar {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 160px;
  gap: 12px;
  margin-bottom: 10px;
}
.search,
.filter {
  box-sizing: border-box;
  width: 100%;
  padding: 10px 12px;
  border: 1px solid #dce4f0;
  border-radius: 9px;
  background: #ffffff;
  color: #25324a;
  font-size: 14px;
}
.search:focus,
.filter:focus {
  outline: 2px solid #c9dcff;
  border-color: #2f6fe4;
}
.result-count {
  margin: 0 0 14px;
  color: #7a869a;
  font-size: 13px;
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
@media (max-width: 560px) {
  .toolbar {
    grid-template-columns: 1fr;
  }
}
</style>
