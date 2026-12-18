<template>
  <div class="sa-focus">
    <div class="sa-card">
      <div class="sa-card-head">
        <div>
          <h3>院校关注</h3>
          <p class="sa-hint">查看院校档案，关注感兴趣的院校，随时了解最新动态。</p>
        </div>
        <button class="sa-btn" :disabled="loading" @click="load">刷新</button>
      </div>

      <p v-if="!userId" class="sa-empty">未获取到登录用户，暂时无法记录浏览和关注。</p>
      <p v-else-if="error" class="sa-error">{{ error }}</p>

      <template v-if="userId">
        <div class="focus-search">
          <input v-model="keyword" type="text" placeholder="搜索院校名称…" />
        </div>

        <div v-if="hotList.length" class="hot-row">
          <span class="hot-label">热门推荐</span>
          <button v-for="hot in hotList" :key="hot.school" type="button" class="hot-chip" @click="onPickHot(hot.school)">
            {{ hot.school }}
          </button>
        </div>

        <div class="focus-column">
          <article v-for="card in filteredCards" :key="card.schoolId" class="focus-row" :class="{ 'is-followed': card.followed }">
            <button type="button" class="focus-name" @click="openSchool(card)">
              {{ card.schoolName }}
            </button>
            <div class="focus-meta">
              关注 {{ card.follows }} 人
              <span v-if="card.followed && card.views"> · 浏览 {{ card.views }} 次</span>
            </div>
            <div class="focus-actions">
              <button
                type="button"
                :class="[card.followed ? 'unfollow' : 'follow', { pending: pendingId === card.schoolId }]"
                :disabled="pendingId === card.schoolId"
                @click="toggleFollow(card)"
              >{{ pendingId === card.schoolId ? '处理中…' : (card.followed ? '取关' : '关注') }}</button>
            </div>
          </article>
          <p v-if="!filteredCards.length && loading" class="sa-empty">加载中…</p>
          <p v-else-if="!filteredCards.length && keyword.trim()" class="sa-empty">未找到匹配的院校</p>
          <p v-else-if="!filteredCards.length" class="sa-empty">还没有关注的院校</p>
        </div>
      </template>
    </div>

    <div class="focus-tracks">
      <div class="sa-card">
        <h3>历史浏览记录</h3>
        <ul class="focus-list history-list">
          <li v-for="item in historyList" :key="item.schoolName">
            <span>{{ item.schoolName }}</span>
            <em>{{ formatTime(item.lastViewTime) }} · {{ item.views }} 次</em>
          </li>
          <li v-if="!historyList.length" class="sa-empty">暂无浏览记录，点击院校名称即可记录</li>
        </ul>
      </div>

      <div class="sa-card">
        <h3>今天关注的院校</h3>
        <ul class="focus-list">
          <li v-for="item in followedTracks" :key="item.schoolName + item.action">
            <span>{{ item.schoolName }}</span>
            <em>关注</em>
          </li>
          <li v-if="!followedTracks.length" class="sa-empty">今天还没有关注院校</li>
        </ul>
      </div>
    </div>

    <div v-if="detail" class="focus-mask" @click.self="closeDetail">
      <section class="focus-detail">
        <header class="focus-detail-head">
          <div>
            <div class="detail-title-row">
              <h3>{{ detail.schoolName }}</h3>
              <span class="level-badge">{{ detail.schoolLevel || '—' }}</span>
            </div>
            <p>{{ detail.region || '—' }} · 院校关注档案</p>
          </div>
          <button class="sa-btn" @click="closeDetail">关闭</button>
        </header>

        <p v-if="detailLoading" class="detail-loading">正在加载院校简历…</p>
        <p v-else-if="detailError" class="sa-error">{{ detailError }}</p>

        <template v-else>
          <div class="detail-overview">
            <div class="overview-item">
              <span>院校层次</span>
              <b>{{ detail.schoolLevel || '—' }}</b>
            </div>
            <div class="overview-item">
              <span>所在地区</span>
              <b>{{ detail.region || '—' }}</b>
            </div>
            <div class="overview-item">
              <span>招生专业</span>
              <b>{{ detailRows.length }} 个</b>
            </div>
            <div class="overview-item">
              <span>计划招生</span>
              <b>{{ totalEnroll ? totalEnroll + ' 人' : '待补充' }}</b>
            </div>
            <div class="overview-item">
              <span>复试线区间</span>
              <b>{{ scoreRange }}</b>
            </div>
            <div class="overview-item">
              <span>报录比区间</span>
              <b>{{ ratioRange }}</b>
            </div>
          </div>

          <p class="detail-summary">{{ detailSummary }}</p>

          <div class="detail-stats">
            <div>
              <span>关注人数</span>
              <b>{{ detail.follows }} 人</b>
            </div>
            <div>
              <span>今日浏览</span>
              <b>{{ detail.views || 0 }} 次</b>
            </div>
            <div>
              <span>实时热度</span>
              <b>{{ detail.heat ?? '—' }}</b>
            </div>
          </div>

          <div class="detail-section">
            <div class="detail-section-head">
              <h4>招生专业档案</h4>
              <span>共 {{ detailRows.length }} 个专业</span>
            </div>
            <div class="detail-majors">
              <article v-for="row in detailRows" :key="row.id" class="detail-major">
                <div class="detail-major-head">
                  <h5>{{ row.major || '专业信息' }}</h5>
                  <span class="major-level">{{ row.schoolLevel || detail.schoolLevel || '—' }}</span>
                </div>
                <div class="detail-grid">
                  <span>往年复试线 <b>{{ formatNum(row.scoreLine) }}</b></span>
                  <span>报录比 <b>{{ formatNum(row.ratio) }}</b></span>
                  <span>招生人数 <b>{{ row.enrollNum ?? '—' }} 人</b></span>
                </div>
              </article>
              <p v-if="!detailRows.length" class="sa-empty">暂无该院校的专业档案</p>
            </div>
          </div>

          <div v-if="compareInfo" class="detail-section">
            <div class="detail-section-head">
              <h4>重点专业档案</h4>
              <span>按最高复试线专业展示</span>
            </div>
            <article class="feature-card">
              <div class="feature-head">
                <h5>{{ compareInfo.major || '重点专业' }}</h5>
                <div v-if="compareInfo.riskTags && compareInfo.riskTags.length" class="risk-tags">
                  <span v-for="tag in compareInfo.riskTags" :key="tag">{{ tag }}</span>
                </div>
              </div>
              <dl class="feature-list">
                <div>
                  <dt>考试科目</dt>
                  <dd>{{ compareInfo.examSubjects || '待补充' }}</dd>
                </div>
                <div>
                  <dt>参考书目</dt>
                  <dd>{{ compareInfo.refBooks || '待补充' }}</dd>
                </div>
                <div>
                  <dt>专业热度</dt>
                  <dd>{{ formatNum(compareInfo.heatScore) }}</dd>
                </div>
              </dl>
            </article>
          </div>

          <p class="focus-detail-tip">点击院校名称已记录一次浏览；关注 / 取关仍可在院校卡片中操作。</p>
        </template>
      </section>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { compareSchools, heatRanking, historyViews, schoolOptions } from '../api'
import { schoolHeatCards, schoolHeatMine, trackSchoolHeat } from '../../../api/study'
import { track } from '../track'

const props = defineProps({
  userId: { type: [Number, String], default: null }
})

const cards = ref([])
const tracks = ref([])
const loading = ref(false)
const error = ref('')
const pendingId = ref(null)
const keyword = ref('')
const hotList = ref([])
const historyList = ref([])
const filteredCards = computed(() => {
  const kw = keyword.value.trim()
  if (!kw) {
    return cards.value.filter((card) => card.followed)
  }
  return cards.value.filter((card) => card.schoolName && card.schoolName.includes(kw))
})

const detail = ref(null)
const detailRows = ref([])
const compareInfo = ref(null)
const detailLoading = ref(false)
const detailError = ref('')

const followedTracks = computed(() => tracks.value.filter((item) => item.action === 'FOLLOW'))
const totalEnroll = computed(() => detailRows.value.reduce((sum, row) => sum + (Number(row.enrollNum) || 0), 0))
const scoreRange = computed(() => rangeOf('scoreLine'))
const ratioRange = computed(() => rangeOf('ratio'))
const detailSummary = computed(() => {
  if (!detail.value) {
    return ''
  }
  const count = detailRows.value.length
  const enroll = totalEnroll.value
  const parts = [
    `${detail.value.schoolName}位于${detail.value.region || '地区待补充'}，院校层次为${detail.value.schoolLevel || '层次待补充'}。`
  ]
  if (count) {
    parts.push(`当前收录 ${count} 个招生专业${enroll ? `，计划招生 ${enroll} 人` : '，招生人数待补充'}。`)
  } else {
    parts.push('当前暂无招生专业档案。')
  }
  parts.push(`复试线区间 ${scoreRange.value}，报录比区间 ${ratioRange.value}。`)
  return parts.join('')
})

watch(() => props.userId, () => load(), { immediate: true })

async function load(silent = false) {
  if (!props.userId) {
    cards.value = []
    tracks.value = []
    return
  }
  if (!silent) {
    loading.value = true
  }
  error.value = ''
  try {
    const [cardsRes, mineRes, historyRes, hotRes] = await Promise.all([
      schoolHeatCards(props.userId),
      schoolHeatMine(props.userId),
      historyViews(props.userId, 10),
      heatRanking(5)
    ])
    if (cardsRes.code === 200) {
      cards.value = cardsRes.data || []
    } else {
      error.value = cardsRes.message || '加载院校列表失败'
    }
    if (mineRes.code === 200) {
      tracks.value = mineRes.data || []
    }
    if (historyRes.code === 200) {
      historyList.value = historyRes.data || []
    }
    if (hotRes.code === 200) {
      hotList.value = hotRes.data || []
    }
  } catch {
    error.value = '加载失败，请确认后端服务已启动'
  } finally {
    loading.value = false
  }
}

function openSchool(card) {
  detail.value = { ...card }
  detailRows.value = []
  compareInfo.value = null
  detailLoading.value = true
  detailError.value = ''
  loadProfile(card.schoolName)

  track(props.userId, 'VIEW', {
    schoolName: card.schoolName,
    majorName: null,
    region: null,
    page: 'focus'
  }, 'focus')

  if (props.userId) {
    trackSchoolHeat({
      userId: props.userId,
      schoolId: card.schoolId,
      schoolName: card.schoolName,
      action: 'VIEW'
    }).then(async (res) => {
      if (res.code === 200) {
        await load(true)
        const updated = cards.value.find((item) => item.schoolId === card.schoolId)
        if (detail.value && updated && detail.value.schoolId === card.schoolId) {
          detail.value.views = updated.views
          detail.value.follows = updated.follows
          detail.value.heat = updated.heat
        }
      } else {
        error.value = res.message || '浏览记录失败'
      }
    })
  }
}

async function loadProfile(schoolName) {
  detailLoading.value = true
  detailError.value = ''
  try {
    const [optionsRes, compareRes] = await Promise.all([
      schoolOptions(schoolName),
      compareSchools({ schoolNames: [schoolName] }).catch(() => null)
    ])
    if (!detail.value || detail.value.schoolName !== schoolName) {
      return
    }
    if (optionsRes.code === 200) {
      detailRows.value = (optionsRes.data || [])
        .filter((row) => row.school === schoolName)
        .sort((a, b) => (Number(b.scoreLine) || 0) - (Number(a.scoreLine) || 0))
    } else {
      detailError.value = optionsRes.message || '院校简历加载失败'
    }
    if (compareRes && compareRes.code === 200 && (compareRes.data || []).length) {
      compareInfo.value = compareRes.data.find((row) => row.school === schoolName) || compareRes.data[0]
    } else {
      compareInfo.value = null
    }
    const firstMajor = detailRows.value[0]
    if (firstMajor || compareInfo.value) {
      detail.value.schoolLevel = firstMajor?.schoolLevel
        || compareInfo.value?.schoolLevel
        || detail.value.schoolLevel
        || '普通'
      detail.value.region = firstMajor?.region
        || compareInfo.value?.region
        || detail.value.region
        || '其他'
    }
  } catch {
    if (detail.value && detail.value.schoolName === schoolName) {
      detailError.value = '院校简历加载失败'
    }
  } finally {
    if (detail.value && detail.value.schoolName === schoolName) {
      detailLoading.value = false
    }
  }
}

function rangeOf(key) {
  const values = detailRows.value
    .map((row) => Number(row[key]))
    .filter((value) => Number.isFinite(value))
  if (!values.length) {
    return '—'
  }
  const min = Math.min(...values)
  const max = Math.max(...values)
  return min === max ? formatNum(min) : `${formatNum(min)} – ${formatNum(max)}`
}

function formatNum(value) {
  const num = Number(value)
  if (!Number.isFinite(num)) {
    return '—'
  }
  return Number.isInteger(num) ? String(num) : String(Number(num.toFixed(2)))
}

function onPickHot(schoolName) {
  const matched = cards.value.find((item) => item.schoolName === schoolName)
  if (matched) {
    openSchool(matched)
  } else {
    keyword.value = schoolName
  }
}

function formatTime(value) {
  if (!value) {
    return '—'
  }
  return String(value).replace('T', ' ').slice(0, 16)
}

async function toggleFollow(card) {
  if (!props.userId || pendingId.value) {
    return
  }
  pendingId.value = card.schoolId
  error.value = ''
  try {
    const res = await trackSchoolHeat({
      userId: props.userId,
      schoolId: card.schoolId,
      schoolName: card.schoolName,
      action: card.followed ? 'UNFOLLOW' : 'FOLLOW'
    })
    if (res.code === 200) {
      await load(true)
      const updated = cards.value.find((item) => item.schoolId === card.schoolId)
      if (detail.value && updated && detail.value.schoolId === card.schoolId) {
        detail.value.follows = updated.follows
        detail.value.followed = updated.followed
      }
    } else {
      error.value = res.message || '操作失败'
    }
  } catch {
    error.value = '操作失败，请稍后重试'
  } finally {
    pendingId.value = null
  }
}

function closeDetail() {
  detail.value = null
  detailRows.value = []
  compareInfo.value = null
  detailError.value = ''
}
</script>

<style scoped>
.sa-focus {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.sa-card {
  background: #fff;
  border: 1px solid #e6e8eb;
  border-radius: 12px;
  padding: 18px 20px;
}
.sa-card-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 12px;
}
.sa-card-head h3,
.focus-tracks h3 {
  margin: 0 0 4px;
  font-size: 16px;
  color: #1f2329;
}
.sa-hint {
  margin: 0;
  font-size: 12px;
  color: #8a9099;
  line-height: 1.6;
}
.sa-btn {
  height: 30px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid #dcdfe3;
  background: #f7f8fa;
  font-size: 12px;
  cursor: pointer;
}
.sa-btn:disabled {
  cursor: default;
  opacity: 0.6;
}
.sa-empty {
  font-size: 12px;
  color: #8a9099;
}
.sa-error {
  margin: 0 0 10px;
  font-size: 12px;
  color: #b42318;
}
.focus-column {
  height: 380px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-right: 4px;
}
.focus-row {
  padding: 14px 16px;
  background: #fbfcfe;
  border: 1px solid var(--color-line);
  border-radius: 10px;
  display: flex;
  align-items: center;
  gap: 14px;
}
.focus-name {
  padding: 0;
  border: 0;
  background: transparent;
  text-align: left;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
  cursor: pointer;
}
.focus-name:hover {
  color: #2563eb;
  text-decoration: underline;
}
.focus-meta {
  flex: 1;
  font-size: 12px;
  color: var(--color-text-muted);
}
.focus-actions {
  display: flex;
  gap: 8px;
}
.focus-actions button {
  min-width: 64px;
  padding: 6px 12px;
  border: 1px solid var(--color-line-strong);
  border-radius: 8px;
  background: #fff;
  color: var(--brand-700);
  font-size: 12px;
  cursor: pointer;
}
.focus-actions button:disabled {
  cursor: default;
  opacity: 0.65;
}
.focus-actions button.follow {
  background: var(--color-primary);
  border-color: var(--color-primary);
  color: #fff;
}
.focus-actions button.unfollow {
  background: #fff;
  border-color: #c9d3e2;
  color: #5a6b85;
}
.focus-tracks {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}
.focus-list {
  list-style: none;
  margin: 8px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.focus-list li {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 13px;
  color: #344054;
  padding-bottom: 8px;
  border-bottom: 1px solid #f0f2f5;
}
.focus-list li:last-child {
  border-bottom: 0;
  padding-bottom: 0;
}
.focus-list em {
  font-style: normal;
  font-size: 12px;
  color: #8a9099;
}
.focus-mask {
  position: fixed;
  inset: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 20px;
  background: rgba(15, 23, 42, 0.45);
}
.focus-detail {
  width: min(680px, 100%);
  max-height: 86vh;
  overflow: auto;
  background: #fff;
  border-radius: 14px;
  padding: 20px 22px;
  box-shadow: 0 24px 60px rgba(15, 23, 42, 0.22);
}
.focus-detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}
.focus-detail-head h3 {
  margin: 0 0 5px;
  font-size: 18px;
  color: #1f2329;
}
.focus-detail-head p {
  margin: 0;
  font-size: 12px;
  color: #8a9099;
}
.detail-title-row {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-bottom: 5px;
}
.detail-title-row h3 {
  margin: 0;
}
.level-badge {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 8px;
  border-radius: 999px;
  background: var(--brand-50);
  color: var(--color-primary);
  font-size: 11px;
  font-weight: 600;
}
.detail-loading {
  margin: 18px 0 4px;
  font-size: 12px;
  color: #8a9099;
}
.detail-overview {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  margin: 16px 0 0;
}
.overview-item {
  padding: 10px 12px;
  background: #f8fafc;
  border: 1px solid #eef1f5;
  border-radius: 9px;
}
.overview-item span {
  display: block;
  font-size: 11px;
  color: #8a9099;
}
.overview-item b {
  display: block;
  margin-top: 4px;
  font-size: 14px;
  color: #1f2329;
}
.detail-summary {
  margin: 12px 0 0;
  padding: 10px 12px;
  border-left: 3px solid var(--color-primary);
  background: #f7f9ff;
  color: #5d6b82;
  font-size: 12px;
  line-height: 1.75;
}
.detail-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  margin: 16px 0;
}
.detail-stats > div {
  padding: 12px 14px;
  background: var(--color-surface-sub);
  border: 1px solid #eef1f5;
  border-radius: 9px;
}
.detail-stats span {
  display: block;
  font-size: 11px;
  color: #8a9099;
}
.detail-stats b {
  display: block;
  margin-top: 4px;
  font-size: 17px;
  color: #1f2329;
}
.detail-section {
  border-top: 1px solid #eef1f5;
  padding-top: 14px;
}
.detail-section + .detail-section {
  margin-top: 16px;
}
.detail-section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.detail-section h4 {
  margin: 0;
  font-size: 13px;
  color: #344054;
}
.detail-section-head span {
  font-size: 11px;
  color: #8a9099;
}
.detail-majors {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.detail-major {
  padding: 12px 14px;
  background: #fbfcfe;
  border: 1px solid var(--color-line);
  border-radius: 9px;
}
.detail-major-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
}
.detail-major h5 {
  margin: 0;
  font-size: 13px;
  color: var(--color-text);
}
.major-level {
  flex: 0 0 auto;
  padding: 2px 7px;
  border-radius: 5px;
  background: #f0f3f8;
  color: #69788f;
  font-size: 10px;
}
.detail-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.detail-grid b {
  color: #1f2329;
}
.feature-card {
  padding: 12px 14px;
  background: #fbfcfe;
  border: 1px solid var(--color-line);
  border-radius: 9px;
}
.feature-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}
.feature-head h5 {
  margin: 0;
  font-size: 13px;
  color: var(--color-text);
}
.risk-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.risk-tags span {
  padding: 2px 7px;
  border-radius: 5px;
  background: #fff2e8;
  color: #b54708;
  font-size: 10px;
}
.feature-list {
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.feature-list > div {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}
.feature-list dt {
  flex: 0 0 64px;
  margin: 0;
  color: #8a9099;
  font-size: 11px;
}
.feature-list dd {
  margin: 0;
  color: #344054;
  font-size: 12px;
  line-height: 1.7;
}
.focus-detail-tip {
  margin: 14px 0 0;
  font-size: 11px;
  color: #8a9099;
}
@media (max-width: 760px) {
  .focus-tracks,
  .detail-overview,
  .detail-stats,
  .detail-grid {
    grid-template-columns: 1fr;
  }
}
.sa-card-head { align-items: center; margin-bottom: 20px; }
.sa-card-head h3, .focus-tracks h3 { font-size: 18px; color: var(--color-text); }
.sa-hint { margin-top: 7px; font-size: 13px; color: var(--color-text-muted); }
.sa-btn { height: 36px; background: var(--color-surface); border-color: var(--color-line-strong); color: var(--color-text-body); }
.sa-btn:hover:not(:disabled) { border-color: var(--color-primary-line); color: var(--color-primary); }
.focus-row { min-width: 0; padding: 16px; background: var(--color-surface); border-radius: var(--radius-md); transition: border-color var(--dur), box-shadow var(--dur); }
.focus-row:hover { border-color: var(--color-primary-line); box-shadow: var(--shadow-sm); }
.focus-row.is-followed { border-color: var(--color-primary-line); background: var(--color-primary-soft); }
.focus-name { flex: 0 0 220px; min-height: 22px; font-size: 14px; line-height: 1.5; overflow-wrap: anywhere; }
.focus-name:hover { color: var(--color-primary); }
.focus-meta { color: var(--color-text-muted); line-height: 1.5; }
.focus-search { margin-bottom: 14px; }
.focus-search input {
  width: 100%;
  height: 38px;
  padding: 0 14px;
  border: 1px solid var(--color-line-strong);
  border-radius: var(--radius-md);
  background: var(--color-surface);
  color: var(--color-text-body);
  font-size: 13px;
}
.focus-search input:focus { outline: none; border-color: var(--color-primary); box-shadow: var(--ring); }
.hot-row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 14px; }
.hot-label { font-size: 12px; color: var(--color-text-muted); }
.hot-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 12px;
  border: 1px solid var(--color-line);
  border-radius: 999px;
  background: var(--color-surface);
  font-size: 12px;
  color: var(--color-text-body);
  cursor: pointer;
}
.hot-chip em { font-style: normal; font-size: 11px; color: var(--color-text-muted); }
.hot-chip:hover { border-color: var(--color-primary-line); color: var(--color-primary); }
.history-list { height: 200px; overflow-y: auto; }
.focus-actions { flex: 0 0 auto; }
.focus-actions button { min-width: 70px; font-weight: 600; }
.focus-actions button.follow { background: var(--color-primary-soft); border-color: var(--color-primary-line); color: var(--color-primary); }
.focus-actions button.follow:hover:not(:disabled) { background: var(--color-primary); color: white; }
.focus-actions button.unfollow { background: var(--color-surface); border-color: var(--color-line-strong); color: var(--color-text-muted); }
.focus-list li { padding: 10px 0; border-color: var(--color-line); }
.focus-list em { color: var(--color-primary); }
</style>
