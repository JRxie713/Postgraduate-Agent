<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { listMockPapers, startMockExam } from '../api'

const emit = defineEmits(['start'])

const papers = ref([])
const loading = ref(false)
const starting = ref(false)
const message = ref('')
const keyword = ref('')
const subject = ref('')
const page = ref(1)
const pageSize = 6

const subjects = computed(() => [...new Set(papers.value.map(paper => paper.examSubject).filter(Boolean))])
const filteredPapers = computed(() => {
  const term = keyword.value.trim().toLowerCase()
  return papers.value.filter(paper => {
    const matchesSubject = !subject.value || paper.examSubject === subject.value
    const matchesKeyword = !term || `${paper.paperName} ${paper.description || ''}`.toLowerCase().includes(term)
    return matchesSubject && matchesKeyword
  })
})

const totalPages = computed(() => Math.max(1, Math.ceil(filteredPapers.value.length / pageSize)))
const pagedPapers = computed(() => {
  const start = (page.value - 1) * pageSize
  return filteredPapers.value.slice(start, start + pageSize)
})
const pageItems = computed(() => {
  const total = totalPages.value
  if (total <= 7) return Array.from({ length: total }, (_, index) => index + 1)

  const items = [1]
  const start = Math.max(2, page.value - 1)
  const end = Math.min(total - 1, page.value + 1)
  if (start > 2) items.push('start-gap')
  for (let item = start; item <= end; item += 1) items.push(item)
  if (end < total - 1) items.push('end-gap')
  items.push(total)
  return items
})

watch([keyword, subject], () => {
  page.value = 1
})

function changePage(nextPage) {
  page.value = Math.min(Math.max(nextPage, 1), totalPages.value)
}

function durationText(paper) {
  const seconds = Number(paper.durationSeconds || 0)
  return seconds > 0 && seconds < 60 ? `${seconds} 秒` : `${paper.durationMinutes} 分钟`
}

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
      <p class="result-count">
        共 {{ filteredPapers.length }} 套试卷 · 每页 {{ pageSize }} 套 · 第 {{ page }} / {{ totalPages }} 页
      </p>
      <p v-if="filteredPapers.length === 0" class="empty">没有符合条件的试卷，请更换关键词或科目。</p>

      <div v-else class="cards">
        <article v-for="paper in pagedPapers" :key="paper.id" class="paper-card">
        <div class="card-top">
          <span class="subject">{{ paper.examSubject || '综合' }}</span>
          <span class="total">{{ paper.totalScore }} 分</span>
        </div>
        <h2>{{ paper.paperName }}</h2>
        <p class="desc">{{ paper.description || '限时独立模考，交卷后查看成绩报告。' }}</p>
        <div class="meta">
          <span>{{ durationText(paper) }}</span>
          <span>{{ paper.questionCount }} 题</span>
        </div>
        <button class="start" type="button" :disabled="starting" @click="start(paper)">
          {{ starting ? '正在生成考试…' : '开始模考' }}
        </button>
        </article>
      </div>

      <nav v-if="filteredPapers.length > pageSize" class="pagination" aria-label="试卷分页">
        <button type="button" class="page-control" :disabled="page === 1" @click="changePage(page - 1)">上一页</button>
        <div class="page-numbers">
          <template v-for="item in pageItems" :key="item">
            <span v-if="typeof item === 'string'" class="page-gap">···</span>
            <button
              v-else
              type="button"
              :class="['page-number', { active: page === item }]"
              :aria-current="page === item ? 'page' : undefined"
              @click="changePage(item)"
            >{{ item }}</button>
          </template>
        </div>
        <button type="button" class="page-control" :disabled="page === totalPages" @click="changePage(page + 1)">下一页</button>
      </nav>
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
  border: 1px dashed var(--color-line-strong);
  border-radius: 12px;
  font-size: 13px;
  color: var(--color-text-muted);
}
.toolbar {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 160px;
  gap: 12px;
  margin-bottom: 12px;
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
  border-color: var(--color-primary);
}
.result-count {
  margin: 0 0 14px;
  color: var(--color-text-muted);
  font-size: 13px;
}
.cards {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}
.paper-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px;
  background: #ffffff;
  border: 1px solid var(--color-line);
  border-radius: 14px;
  box-shadow: 0 8px 24px rgba(28, 63, 122, 0.04);
  transition: transform 0.2s ease, box-shadow 0.2s ease, border-color 0.2s ease;
}
.paper-card:hover {
  transform: translateY(-3px);
  border-color: #c9dcff;
  box-shadow: 0 14px 30px rgba(28, 63, 122, 0.1);
}
.card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.subject {
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--brand-50);
  color: var(--brand-700);
  font-size: 11px;
}
.total {
  font-size: 12px;
  color: var(--color-primary);
  font-weight: 600;
}
h2 {
  margin: 0;
  font-size: 15px;
  line-height: 1.45;
}
.desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.55;
  color: var(--color-text-muted);
  min-height: 38px;
}
.meta {
  display: flex;
  gap: 14px;
  font-size: 11px;
  color: var(--color-text-body);
}
.start {
  margin-top: 4px;
  padding: 9px 12px;
  border: none;
  border-radius: 9px;
  background: var(--color-primary);
  color: #ffffff;
  font-size: 13px;
  cursor: pointer;
}
.start:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
.pagination {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin: 28px 0 8px;
}
.page-numbers {
  display: flex;
  align-items: center;
  gap: 6px;
}
.page-control,
.page-number {
  min-width: 36px;
  height: 36px;
  padding: 0 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: 9px;
  background: #ffffff;
  color: var(--color-text-body);
  font-size: 13px;
  cursor: pointer;
}
.page-control:hover:not(:disabled),
.page-number:hover:not(.active) {
  border-color: var(--color-primary-line);
  color: var(--brand-700);
}
.page-number.active {
  border-color: var(--color-primary);
  background: var(--color-primary);
  color: #ffffff;
  font-weight: 600;
}
.page-control:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.page-gap {
  min-width: 20px;
  color: var(--color-text-faint);
  text-align: center;
}
@media (max-width: 900px) {
  .cards {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 560px) {
  .toolbar {
    grid-template-columns: 1fr;
  }
  .cards {
    grid-template-columns: 1fr;
  }
  .pagination {
    gap: 6px;
  }
  .page-numbers {
    gap: 3px;
  }
  .page-control {
    padding: 0 8px;
  }
  .page-number {
    min-width: 32px;
    padding: 0 7px;
  }
}
</style>
