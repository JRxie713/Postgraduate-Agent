<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { searchAll, searchSemantic, searchSuggest, searchTypes } from './api'
import BackToTop from '../../components/BackToTop.vue'

const TYPE_LABEL = {
  question: '题目',
  school_major: '院校专业',
  policy: '政策',
  interview: '面试'
}

const keyword = ref('')
const activeKeyword = ref('')
const mode = ref('fulltext') // fulltext | semantic
const docType = ref('')
const types = ref([])

const suggestions = ref([])
const showSuggest = ref(false)
const suggestLoading = ref(false)

const loading = ref(false)
const errorMsg = ref('')
const result = ref(null) // { items, total, page, size, pinyin, mode }

const page = ref(1)
const jumpPage = ref(1)
const size = 10
const totalPages = computed(() => Math.max(1, Math.ceil((result.value?.total || 0) / size)))
const paginationItems = computed(() => {
  const total = totalPages.value
  const current = page.value
  if (total <= 7) return Array.from({ length: total }, (_, index) => index + 1)

  const visible = new Set([1, total])
  for (let p = current - 2; p <= current + 2; p++) {
    if (p >= 1 && p <= total) visible.add(p)
  }
  const pages = [...visible].sort((a, b) => a - b)
  const items = []
  pages.forEach((p, index) => {
    if (index > 0 && p - pages[index - 1] > 1) items.push(`gap-${p}`)
    items.push(p)
  })
  return items
})

let suggestTimer = null

onMounted(async () => {
  const res = await searchTypes()
  if (res.code === 200 && Array.isArray(res.data)) {
    types.value = res.data
  }
})

onUnmounted(() => {
  if (suggestTimer) clearTimeout(suggestTimer)
})

// ===== 联想提示：输入防抖 =====
function onInput() {
  if (suggestTimer) clearTimeout(suggestTimer)
  const kw = keyword.value.trim()
  if (!kw) {
    suggestions.value = []
    showSuggest.value = false
    return
  }
  suggestTimer = setTimeout(fetchSuggest, 280)
}

async function fetchSuggest() {
  const kw = keyword.value.trim()
  if (!kw) return
  suggestLoading.value = true
  try {
    const res = await searchSuggest(kw)
    if (res.code === 200) {
      suggestions.value = res.data?.suggestions || []
      showSuggest.value = suggestions.value.length > 0
    }
  } finally {
    suggestLoading.value = false
  }
}

function pickSuggestion(s) {
  keyword.value = s
  showSuggest.value = false
  doSearch()
}

function blurHide() {
  // 延迟隐藏，保证点击联想项先触发
  setTimeout(() => { showSuggest.value = false }, 150)
}

// ===== 执行搜索 =====
async function doSearch(p = 1) {
  const kw = keyword.value.trim()
  activeKeyword.value = kw
  page.value = p
  jumpPage.value = p
  errorMsg.value = ''
  if (!kw) {
    result.value = null
    return
  }
  loading.value = true
  try {
    const res = mode.value === 'semantic'
      ? await searchSemantic(kw, { page: p, size })
      : await searchAll(kw, { docType: docType.value, page: p, size })
    if (res.code === 200) {
      result.value = res.data
    } else {
      errorMsg.value = res.message || '搜索失败'
      result.value = null
    }
  } catch {
    errorMsg.value = '网络异常，请稍后重试'
    result.value = null
  } finally {
    loading.value = false
  }
}

function switchMode(m) {
  mode.value = m
  if (activeKeyword.value) doSearch(1)
}

function switchType(t) {
  docType.value = docType.value === t ? '' : t
  if (activeKeyword.value) doSearch(1)
}

function goPage(p) {
  if (p < 1 || p > totalPages.value || p === page.value) return
  doSearch(p)
}

function jumpToPage() {
  const target = Math.trunc(Number(jumpPage.value))
  if (!Number.isFinite(target)) {
    jumpPage.value = page.value
    return
  }
  jumpPage.value = Math.min(totalPages.value, Math.max(1, target))
  goPage(jumpPage.value)
}

// ===== 结果展示辅助 =====
function metaOf(item) {
  const parts = []
  if (item.school) parts.push(item.school)
  if (item.major) parts.push(item.major)
  if (item.scoreLine != null) parts.push(`分数线 ${item.scoreLine}`)
  if (item.enrollNum != null) parts.push(`招生 ${item.enrollNum}`)
  if (item.category) parts.push(item.category)
  if (item.difficulty) parts.push(`难度 ${item.difficulty}`)
  if (item.noticeType) parts.push(item.noticeType)
  if (item.effectTime) parts.push(item.effectTime)
  return parts.join(' · ')
}

function snippet(item) {
  if (item.highlightedContent) return item.highlightedContent
  const c = item.content || ''
  return c.length > 160 ? c.slice(0, 160) + '…' : c
}

const showPinyinHint = computed(() => {
  const pinyin = result.value?.pinyin
  return mode.value === 'fulltext' && pinyin && pinyin !== activeKeyword.value
})
</script>

<template>
  <div class="search-page">
    <header class="search-head">
      <h2 class="search-title">全文搜索</h2>
      <p class="search-sub">支持关键词高亮 · 错别字拼音纠错 · BM25 + 向量混合相关性排序</p>
    </header>

    <!-- 搜索框 + 联想 -->
    <div class="search-box">
      <div class="search-input-wrap" @focusin="showSuggest = suggestions.length > 0" @focusout="blurHide">
        <input
          v-model="keyword"
          class="search-input"
          type="text"
          placeholder="输入关键词，试试打个同音错别字（如「政治」→「证治」）"
          @input="onInput"
          @keyup.enter="doSearch(1)"
        />
        <button class="search-btn" type="button" @click="doSearch(1)">搜索</button>

        <ul v-if="showSuggest" class="suggest-dropdown">
          <li v-if="suggestLoading" class="suggest-loading">联想中…</li>
          <li
            v-for="s in suggestions"
            :key="s"
            class="suggest-item"
            @mousedown.prevent="pickSuggestion(s)"
          >{{ s }}</li>
        </ul>
      </div>
    </div>

    <!-- 模式切换 + 类型筛选 -->
    <div class="search-toolbar">
      <div class="mode-switch">
        <button :class="['mode-btn', { active: mode === 'fulltext' }]" type="button" @click="switchMode('fulltext')">全文检索</button>
        <button :class="['mode-btn', { active: mode === 'semantic' }]" type="button" @click="switchMode('semantic')">语义搜索</button>
      </div>
      <div v-if="mode === 'fulltext'" class="type-chips">
        <button
          v-for="t in types"
          :key="t.value"
          :class="['chip', { active: docType === t.value }]"
          type="button"
          @click="switchType(t.value)"
        >{{ t.label }}</button>
      </div>
    </div>

    <!-- 状态提示 -->
    <p v-if="errorMsg" class="search-error">{{ errorMsg }}</p>
    <p v-if="showPinyinHint" class="pinyin-hint">
      已按拼音「{{ result.pinyin }}」容错匹配同音错别字
    </p>
    <p v-if="result?.mode === 'fallback_fulltext'" class="pinyin-hint">
      语义向量暂不可用，已自动降级为全文检索
    </p>
    <p v-if="result?.mode === 'hybrid'" class="ranking-hint">
      混合相关性排序：关键词 BM25 × {{ result.keywordWeight }} + 向量相似度 × {{ result.vectorWeight }}
    </p>

    <!-- 结果列表 -->
    <div v-if="loading" class="search-loading">搜索中…</div>

    <div v-else-if="result" class="search-results">
      <p class="result-count">共找到 {{ result.total }} 条结果</p>

      <div v-if="result.items.length === 0" class="empty-state">
        没有找到与「{{ activeKeyword }}」相关的内容，换个关键词试试吧。
      </div>

      <article v-for="item in result.items" :key="item.id" class="result-card">
        <div class="result-top">
          <span class="doc-badge">{{ TYPE_LABEL[item.docType] || item.docType }}</span>
          <h3 class="result-title">
            <span v-if="item.highlightedTitle" v-html="item.highlightedTitle" />
            <span v-else>{{ item.title }}</span>
          </h3>
          <span v-if="item.relevanceScore != null" class="relevance-score">
            相关性 {{ Number(item.relevanceScore).toFixed(4) }}
          </span>
        </div>
        <p class="result-snippet">
          <span v-if="item.highlightedContent" v-html="snippet(item)" />
          <span v-else>{{ snippet(item) }}</span>
        </p>
        <p v-if="metaOf(item)" class="result-meta">{{ metaOf(item) }}</p>
      </article>

      <!-- 智能分页：少量页全部展示，大量页保留首尾与当前页附近页码 -->
      <div v-if="totalPages > 1" class="pagination-wrap">
        <div class="pagination">
          <button type="button" :disabled="page <= 1" @click="goPage(1)">首页</button>
          <button type="button" :disabled="page <= 1" @click="goPage(page - 1)">上一页</button>
          <template v-for="item in paginationItems" :key="item">
            <button
              v-if="typeof item === 'number'"
              type="button"
              class="page-number"
              :class="{ active: item === page }"
              :aria-current="item === page ? 'page' : undefined"
              @click="goPage(item)"
            >{{ item }}</button>
            <span v-else class="page-ellipsis">…</span>
          </template>
          <button type="button" :disabled="page >= totalPages" @click="goPage(page + 1)">下一页</button>
          <button type="button" :disabled="page >= totalPages" @click="goPage(totalPages)">末页</button>
        </div>
        <div class="page-jump">
          <span>共 {{ totalPages }} 页，跳至</span>
          <input
            v-model.number="jumpPage"
            type="number"
            min="1"
            :max="totalPages"
            aria-label="跳转页码"
            @keyup.enter="jumpToPage"
          >
          <span>页</span>
          <button type="button" @click="jumpToPage">确定</button>
        </div>
      </div>
    </div>

    <div v-else class="empty-state">输入关键词开始搜索，支持联想提示与错别字纠错。</div>
    <BackToTop />
  </div>
</template>

<style scoped>
.search-page {
  max-width: 880px;
  margin: 0 auto;
  padding: 8px 4px 40px;
  color: #1f2937;
}
.search-head { margin-bottom: 18px; }
.search-title { margin: 0; font-size: 24px; font-weight: 700; }
.search-sub { margin: 4px 0 0; color: #6b7280; font-size: 13px; }

.search-box { margin-bottom: 14px; }
.search-input-wrap { position: relative; display: flex; gap: 8px; }
.search-input {
  flex: 1; padding: 11px 14px; font-size: 15px; border: 1px solid #d1d5db;
  border-radius: 8px; outline: none; transition: border-color .15s;
}
.search-input:focus { border-color: #6366f1; }
.search-btn {
  padding: 0 22px; font-size: 15px; color: #fff; background: #6366f1;
  border: none; border-radius: 8px; cursor: pointer;
}
.search-btn:hover { background: #4f46e5; }

.suggest-dropdown {
  position: absolute; top: calc(100% + 4px); left: 0; right: 78px; z-index: 20;
  margin: 0; padding: 6px 0; list-style: none; background: #fff;
  border: 1px solid #e5e7eb; border-radius: 8px; box-shadow: 0 8px 24px rgba(0,0,0,.08);
  max-height: 280px; overflow-y: auto;
}
.suggest-item {
  padding: 8px 14px; cursor: pointer; font-size: 14px; color: #374151;
}
.suggest-item:hover { background: #f3f4f6; }
.suggest-loading { padding: 8px 14px; color: #9ca3af; font-size: 13px; }

.search-toolbar {
  display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 14px;
}
.mode-switch { display: inline-flex; border: 1px solid #d1d5db; border-radius: 8px; overflow: hidden; }
.mode-btn {
  padding: 6px 16px; font-size: 13px; background: #fff; border: none; cursor: pointer; color: #4b5563;
}
.mode-btn.active { background: #6366f1; color: #fff; }
.type-chips { display: flex; flex-wrap: wrap; gap: 8px; }
.chip {
  padding: 5px 14px; font-size: 12px; border: 1px solid #d1d5db; border-radius: 999px;
  background: #fff; cursor: pointer; color: #4b5563;
}
.chip.active { background: #eef2ff; border-color: #6366f1; color: #4338ca; }

.pinyin-hint {
  margin: 0 0 12px; padding: 7px 12px; font-size: 12px; color: #92400e;
  background: #fef3c7; border-radius: 6px;
}
.ranking-hint {
  margin: 0 0 12px; padding: 7px 12px; font-size: 12px; color: #3730a3;
  background: #eef2ff; border-radius: 6px;
}
.search-error {
  margin: 0 0 12px; padding: 7px 12px; font-size: 12px; color: #b91c1c;
  background: #fee2e2; border-radius: 6px;
}

.search-loading, .empty-state {
  padding: 40px 0; text-align: center; color: #9ca3af; font-size: 14px;
}
.result-count { margin: 0 0 12px; font-size: 13px; color: #6b7280; }
.result-card {
  padding: 14px 16px; margin-bottom: 10px; background: #fff; border: 1px solid #eef0f3;
  border-radius: 10px; transition: box-shadow .15s;
}
.result-card:hover { box-shadow: 0 4px 14px rgba(0,0,0,.06); }
.result-top { display: flex; align-items: center; gap: 10px; }
.doc-badge {
  flex-shrink: 0; font-size: 11px; padding: 2px 8px; border-radius: 4px;
  background: #eef2ff; color: #4338ca;
}
.result-title { margin: 0; font-size: 16px; font-weight: 600; line-height: 1.4; }
.relevance-score { margin-left: auto; flex-shrink: 0; font-size: 11px; color: #4f46e5; }
.result-snippet { margin: 8px 0 0; font-size: 13px; color: #4b5563; line-height: 1.6; }
.result-meta { margin: 8px 0 0; font-size: 12px; color: #9ca3af; }

.pagination-wrap { margin-top: 18px; display: flex; flex-direction: column; align-items: center; gap: 10px; }
.pagination { display: flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 7px; }
.pagination button, .page-jump button {
  min-width: 34px; padding: 5px 10px; font-size: 13px; border: 1px solid #d1d5db; background: #fff;
  border-radius: 6px; cursor: pointer; color: #4b5563;
}
.pagination button:hover:not(:disabled), .page-jump button:hover { border-color: #6366f1; color: #4f46e5; }
.pagination button:disabled { opacity: .45; cursor: not-allowed; }
.pagination .page-number.active { background: #6366f1; border-color: #6366f1; color: #fff; }
.page-ellipsis { padding: 0 3px; color: #9ca3af; }
.page-jump { display: flex; align-items: center; gap: 7px; font-size: 12px; color: #6b7280; }
.page-jump input {
  width: 54px; padding: 5px 6px; border: 1px solid #d1d5db; border-radius: 6px;
  text-align: center; outline: none;
}
.page-jump input:focus { border-color: #6366f1; }

:deep(mark) { background: #fff3a3; color: #b45309; border-radius: 3px; padding: 0 2px; }
</style>
