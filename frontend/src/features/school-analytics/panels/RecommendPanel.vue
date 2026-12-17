<template>
  <div class="sa-recommend">
    <div class="sa-card">
      <div class="sa-card-head">
        <div>
          <h3>择校条件</h3>
          <p class="sa-hint">填写预估分数与偏好，系统按「分差 + 报录比修正 + 风险偏好」生成冲稳保三档。</p>
        </div>
      </div>

      <div class="sa-form">
        <label>
          <span>目标专业</span>
          <input v-model.trim="form.major" placeholder="例如 计算机科学与技术 / 电子信息" />
        </label>
        <label>
          <span>意向地区</span>
          <select v-model="form.region">
            <option value="">不限</option>
            <option v-for="r in regions" :key="r" :value="r">{{ r }}</option>
          </select>
        </label>
        <label>
          <span>预估初试分数</span>
          <input v-model.number="form.score" type="number" min="200" max="500" />
        </label>
        <label>
          <span>院校层次</span>
          <select v-model="form.schoolLevel">
            <option value="">不限</option>
            <option value="985">985</option>
            <option value="211">211 及以上</option>
            <option value="双一流">双一流</option>
            <option value="普通">普通院校</option>
          </select>
        </label>
        <label>
          <span>风险偏好</span>
          <select v-model="form.riskPreference">
            <option value="保守">保守：优先上岸</option>
            <option value="均衡">均衡：冲稳保各一档</option>
            <option value="激进">激进：愿意搏一把</option>
          </select>
        </label>
        <button class="sa-btn sa-btn-primary" :disabled="loading" @click="submit">
          {{ loading ? '生成中…' : '生成冲稳保方案' }}
        </button>
      </div>

      <p v-if="error" class="sa-error">{{ error }}</p>
    </div>

    <p class="sa-stream" :class="streamState" role="status" aria-live="polite">
      {{ streamMessage }}
      <span v-if="criteria"> · 最近结果 {{ timeLabel(lastPush) }} · 最近心跳 {{ timeLabel(lastHeartbeat) }} · 行为特征 {{ timeLabel(featureUpdatedAt) }}</span>
    </p>
    <div v-if="result" class="sa-card">
      <div class="sa-card-head">
        <div>
          <h3>推荐结果</h3>
          <p class="sa-hint">{{ result.strategyNote }}</p>
        </div>
        <span class="sa-stamp">{{ generatedText }}</span>
      </div>

      <div v-if="result.profile" class="sa-profile">
        <div class="sa-profile-main">
          <strong>{{ result.profile.activeLabel }}</strong>
          <span>活跃度 {{ result.profile.activeScore }} / 100</span>
        </div>
        <div class="sa-profile-stats">
          <span>浏览 {{ result.profile.viewCount }}</span>
          <span>搜索 {{ result.profile.searchCount }}</span>
          <span>收藏 {{ result.profile.favoriteCount }}</span>
          <span>对比 {{ result.profile.compareCount }}</span>
          <span>停留 {{ result.profile.staySeconds }}s</span>
        </div>
        <div v-if="result.profile.topSchools?.length" class="sa-profile-top">
          最关注：
          <b v-for="item in result.profile.topSchools" :key="item.school">{{ item.school }}（{{ item.score }}）</b>
        </div>
      </div>

      <div class="sa-columns">
        <section v-for="column in columns" :key="column.key" class="sa-column">
          <header :class="['sa-column-head', column.key]">
            <strong>{{ column.title }}</strong>
            <span>{{ column.desc }}</span>
          </header>
          <p v-if="!column.items.length" class="sa-empty">暂无符合条件的院校</p>
          <article v-for="item in column.items" :key="item.id" class="sa-school">
            <div class="sa-school-top">
              <div>
                <h4>{{ item.school }}</h4>
                <p class="sa-meta">{{ item.major }} · {{ item.schoolLevel }} · {{ item.region }}</p>
              </div>
              <span :class="['sa-tag', item.riskLevel]">{{ item.riskLevel }}</span>
            </div>
            <div class="sa-figures">
              <span>复试线 {{ item.scoreLine ?? '—' }}</span>
              <span>分差 {{ item.scoreGap >= 0 ? '+' : '' }}{{ item.scoreGap }}</span>
              <span>报录比 {{ item.ratio ?? '—' }}</span>
              <span>招生 {{ item.enrollNum ?? '—' }}</span>
            </div>
            <div class="sa-prob">
              <span>上岸概率 {{ percent(item.probabilityLow) }} ~ {{ percent(item.probabilityHigh) }}</span>
              <div class="sa-bar"><i :style="{ width: percent(item.probabilityHigh) }"></i></div>
            </div>
            <div class="sa-heat-line">今日热度 {{ item.heatScore }} · 行为兴趣 {{ item.behaviorScore || 0 }} / 100</div>
            <ul class="sa-reasons">
              <li v-for="reason in item.reasons" :key="reason">{{ reason }}</li>
            </ul>
            <ul class="sa-risks">
              <li v-for="risk in item.risks" :key="risk">{{ risk }}</li>
            </ul>
            <div class="sa-actions">
              <button class="sa-btn" @click="viewSchool(item)">浏览详情</button>
              <button class="sa-btn" @click="toggleFavorite(item)">
                {{ favorites.has(item.school) ? '取消收藏' : '收藏院校' }}
              </button>
              <button class="sa-btn" @click="addCompare(item)">加入对比</button>
            </div>
          </article>
        </section>
      </div>

      <div v-if="result.notRecommended?.length" class="sa-not-recommended">
        <h4>暂不建议（分数差距较大）</h4>
        <p v-for="item in result.notRecommended" :key="item.id">
          {{ item.school }} · {{ item.major }}：分差 {{ item.scoreGap }} 分，建议先提升分数或换层次更匹配的院校
        </p>
      </div>
    </div>

    <div v-if="detail" class="sa-mask" @click.self="closeDetail">
      <div class="sa-detail">
        <div class="sa-detail-head">
          <div>
            <h3>{{ detail.school }}</h3>
            <p class="sa-meta">{{ detail.major }} · {{ detail.schoolLevel }} · {{ detail.region }}</p>
          </div>
          <button class="sa-btn" @click="closeDetail">关闭</button>
        </div>
        <div class="sa-detail-grid">
          <div><span>往年复试线</span><b>{{ detail.scoreLine ?? '—' }}</b></div>
          <div><span>报录比</span><b>{{ detail.ratio ?? '—' }}</b></div>
          <div><span>招生人数</span><b>{{ detail.enrollNum ?? '—' }}</b></div>
          <div><span>与你的分差</span><b>{{ detail.scoreGap }} 分</b></div>
          <div><span>上岸概率</span><b>{{ percent(detail.probabilityLow) }} ~ {{ percent(detail.probabilityHigh) }}</b></div>
          <div><span>今日热度</span><b>{{ detail.heatScore }}</b></div>
        </div>
        <div class="sa-detail-block">
          <h4>推荐理由</h4>
          <ul class="sa-reasons"><li v-for="r in detail.reasons" :key="r">{{ r }}</li></ul>
        </div>
        <div class="sa-detail-block">
          <h4>风险提示</h4>
          <ul class="sa-risks"><li v-for="r in detail.risks" :key="r">{{ r }}</li></ul>
        </div>
        <div class="sa-detail-block">
          <h4>考试科目</h4>
          <p>{{ detail.examSubjects || '暂无考试科目信息' }}</p>
        </div>
        <p class="sa-detail-foot">停留计时已开启，关闭时会自动上报 STAY 埋点（当前已停留 {{ dwellSeconds }} 秒）</p>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { recommendSchools, schoolOptions } from '../api'
import { startRecommendationStream } from '../recommendationStream'
import { track, trackStayOnLeave } from '../track'

const props = defineProps({
  userId: { type: [Number, String], default: null },
  active: { type: Boolean, default: true }
})
const emit = defineEmits(['compare'])

const regions = ref([])
const streamState = ref('idle')
const streamMessage = ref('生成方案后，将按近期行为实时更新推荐')
const lastPush = ref(0)
const lastHeartbeat = ref(0)
const featureUpdatedAt = ref(0)
const criteria = ref(null)
let stopStream = null, disposed = false, submission = 0
function stopPush() { stopStream?.(); stopStream = null }
function syncPush() {
  stopPush()
  if (disposed || !criteria.value || !props.userId) return
  if (document.hidden || !props.active) {
    streamState.value = 'paused'
    streamMessage.value = '页面已暂停推送，返回后自动同步最新结果'
    return
  }
  stopStream = startRecommendationStream(criteria.value, {
    onResult: (payload) => {
      result.value = payload.result
      lastPush.value = payload.updatedAt
      featureUpdatedAt.value = payload.featureUpdatedAt
    },
    onStatus: (state, message) => { streamState.value = state; streamMessage.value = message },
    onHeartbeat: (payload) => { lastHeartbeat.value = payload.at; featureUpdatedAt.value = payload.featureUpdatedAt }
  })
}
watch(() => props.active, syncPush)
watch(() => props.userId, () => {
  stopPush(); submission++; criteria.value = null; result.value = null; favorites.clear()
  loading.value = false
  lastPush.value = 0; lastHeartbeat.value = 0; featureUpdatedAt.value = 0
  streamState.value = 'idle'; streamMessage.value = '生成方案后，将按近期行为实时更新推荐'
})
function timeLabel(value) { return value ? new Date(value).toLocaleTimeString('zh-CN') : '暂无' }


onMounted(async () => {
  document.addEventListener('visibilitychange', syncPush)
  try {
    const res = await schoolOptions()
    if (res.code === 200) {
      const names = new Set((res.data || []).map((item) => item.region).filter((r) => r && r !== '其他'))
      regions.value = Array.from(names).sort((a, b) => a.localeCompare(b, 'zh-Hans-CN'))
    }
  } catch {
    // 地区选项加载失败不阻塞推荐表单，仍可切「不限」
  }
})

const form = reactive({
  major: '计算机科学与技术',
  region: '',
  score: 350,
  schoolLevel: '',
  riskPreference: '均衡'
})

const loading = ref(false)
const error = ref('')
const result = ref(null)
const favorites = reactive(new Set())
const detail = ref(null)
const detailStartedAt = ref(0)
const dwellSeconds = ref(0)
let dwellTimer = null

const columns = computed(() => [
  { key: 'rush', title: '冲', desc: '略高于当前水平', items: result.value?.rush || [] },
  { key: 'steady', title: '稳', desc: '分数匹配度较高', items: result.value?.steady || [] },
  { key: 'safe', title: '保', desc: '兜底选择', items: result.value?.safe || [] }
])

const generatedText = computed(() => {
  if (!result.value?.generatedAt) {
    return ''
  }
  return String(result.value.generatedAt).replace('T', ' ').slice(0, 19)
})

async function submit() {
  if (!form.major || !form.score) {
    error.value = '请填写目标专业与预估分数'
    return
  }
  stopPush()
  criteria.value = null
  streamState.value = 'connecting'
  streamMessage.value = '正在生成新方案，旧结果暂时保留'
  const requestId = ++submission
  const requested = { ...form, userId: props.userId, limit: 5 }
  error.value = ''
  loading.value = true
  track(props.userId, 'SEARCH', { majorName: form.major, page: 'recommend' })
  try {
    const res = await recommendSchools(requested)
    if (disposed || requestId !== submission) return
    if (res.code === 200) {
      result.value = res.data
      criteria.value = requested
      syncPush()
    } else {
      error.value = res.message || '推荐失败'
      streamState.value = 'stale'; streamMessage.value = '新方案生成失败，请重试'
    }
  } catch {
    if (disposed || requestId !== submission) return
    error.value = '请求异常，请确认后端已启动'
    streamState.value = 'stale'; streamMessage.value = '请求中断，请重试'
  } finally {
    loading.value = false
  }
}

function toggleFavorite(item) {
  if (favorites.has(item.school)) {
    favorites.delete(item.school)
    track(props.userId, 'UNFAVORITE', { schoolName: item.school, majorName: item.major, region: item.region, page: 'recommend' })
  } else {
    favorites.add(item.school)
    track(props.userId, 'FAVORITE', { schoolName: item.school, majorName: item.major, region: item.region, page: 'recommend' })
  }
  // 画像与推荐结果由聚合完成后的推送统一更新。
}

function addCompare(item) {
  track(props.userId, 'COMPARE', { schoolName: item.school, majorName: item.major, region: item.region, page: 'recommend' })
  emit('compare', item.school)
}

function viewSchool(item) {
  detail.value = item
  detailStartedAt.value = Date.now()
  dwellSeconds.value = 0
  track(props.userId, 'VIEW', {
    schoolName: item.school,
    majorName: item.major,
    region: item.region,
    page: 'recommend-detail'
  })
  if (dwellTimer) {
    clearInterval(dwellTimer)
  }
  dwellTimer = setInterval(() => {
    dwellSeconds.value = Math.round((Date.now() - detailStartedAt.value) / 1000)
  }, 1000)
}

function closeDetail() {
  if (detailStartedAt.value) {
    const duration = Date.now() - detailStartedAt.value
    trackStayOnLeave(props.userId, duration, detail.value?.school || '', 'recommend-detail')
  }
  detailStartedAt.value = 0
  detail.value = null
  if (dwellTimer) {
    clearInterval(dwellTimer)
    dwellTimer = null
  }
  // 画像与推荐结果由聚合完成后的推送统一更新。
}

onBeforeUnmount(() => {
  disposed = true
  submission++
  stopPush()
  document.removeEventListener('visibilitychange', syncPush)
  if (detail.value) {
    closeDetail()
  }
})

function percent(value) {
  if (value === null || value === undefined) {
    return '—'
  }
  return `${Math.round(Number(value) * 100)}%`
}
</script>

<style scoped>
.sa-recommend {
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
.sa-card-head h3 {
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
.sa-stamp {
  font-size: 12px;
  color: #8a9099;
  white-space: nowrap;
}
.sa-form {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
  gap: 12px;
  align-items: end;
}
.sa-form label {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
  color: #5a616b;
}
.sa-form input,
.sa-form select {
  height: 34px;
  border: 1px solid #dcdfe3;
  border-radius: 8px;
  padding: 0 10px;
  font-size: 13px;
  color: #1f2329;
  background: #fff;
}
.sa-btn {
  height: 34px;
  padding: 0 14px;
  border-radius: 8px;
  border: 1px solid #dcdfe3;
  background: #f7f8fa;
  color: #1f2329;
  font-size: 13px;
  cursor: pointer;
}
.sa-btn:hover {
  border-color: #c0c4cc;
}
.sa-btn-primary {
  background: #2563eb;
  border-color: #2563eb;
  color: #fff;
}
.sa-btn-primary:hover {
  background: var(--color-primary);
}
.sa-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
.sa-error {
  margin: 10px 0 0;
  color: #d92d20;
  font-size: 13px;
}
.sa-profile {
  border: 1px dashed #d7dbe0;
  border-radius: 10px;
  padding: 12px 14px;
  background: #fbfcfd;
  margin-bottom: 14px;
  font-size: 12px;
  color: #5a616b;
}
.sa-profile-main {
  display: flex;
  justify-content: space-between;
  color: #1f2329;
  margin-bottom: 6px;
}
.sa-profile-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}
.sa-profile-top {
  margin-top: 8px;
  color: #344054;
}
.sa-profile-top b {
  margin-right: 10px;
  font-weight: 600;
}
.sa-columns {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}
.sa-column-head {
  border-radius: 8px;
  padding: 8px 12px;
  margin-bottom: 10px;
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.sa-column-head strong {
  font-size: 15px;
}
.sa-column-head span {
  font-size: 12px;
  opacity: 0.8;
}
.sa-column-head.rush {
  background: #fff1f0;
  color: #b42318;
}
.sa-column-head.steady {
  background: #edf7ed;
  color: #067647;
}
.sa-column-head.safe {
  background: #eff4ff;
  color: #1849a9;
}
.sa-school {
  border: 1px solid #e6e8eb;
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 12px;
  background: #fff;
}
.sa-school-top {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  align-items: flex-start;
}
.sa-school-top h4 {
  margin: 0;
  font-size: 14px;
  color: #1f2329;
}
.sa-meta {
  margin: 4px 0 0;
  font-size: 11px;
  color: #8a9099;
}
.sa-tag {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  white-space: nowrap;
}
.sa-tag.冲 {
  background: #fff1f0;
  color: #b42318;
}
.sa-tag.稳 {
  background: #edf7ed;
  color: #067647;
}
.sa-tag.保 {
  background: #eff4ff;
  color: #1849a9;
}
.sa-tag.不建议 {
  background: #f4f4f5;
  color: #6b7280;
}
.sa-figures {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 8px;
  font-size: 11px;
  color: #5a616b;
}
.sa-prob {
  margin-top: 8px;
  font-size: 11px;
  color: #5a616b;
}
.sa-bar {
  height: 6px;
  border-radius: 999px;
  background: #eceff3;
  margin-top: 4px;
  overflow: hidden;
}
.sa-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #2563eb, #7c9ef5);
}
.sa-heat-line {
  margin-top: 8px;
  font-size: 11px;
  color: #b45309;
}
.sa-reasons,
.sa-risks {
  margin: 8px 0 0;
  padding-left: 16px;
  font-size: 11px;
  line-height: 1.7;
}
.sa-reasons {
  color: #475467;
}
.sa-risks {
  color: #b42318;
}
.sa-actions {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}
.sa-actions .sa-btn {
  flex: 1;
  height: 30px;
  font-size: 12px;
}
.sa-empty {
  font-size: 12px;
  color: #8a9099;
}
.sa-not-recommended {
  margin-top: 16px;
  border-top: 1px dashed #e6e8eb;
  padding-top: 12px;
}
.sa-not-recommended h4 {
  margin: 0 0 8px;
  font-size: 13px;
  color: #6b7280;
}
.sa-not-recommended p {
  margin: 4px 0;
  font-size: 12px;
  color: #6b7280;
}
.sa-mask {
  position: fixed;
  inset: 0;
  background: rgba(17, 24, 39, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 60;
  padding: 24px;
}
.sa-detail {
  background: #fff;
  border-radius: 14px;
  width: min(620px, 100%);
  max-height: 86vh;
  overflow: auto;
  padding: 20px 22px;
}
.sa-detail-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 14px;
}
.sa-detail-head h3 {
  margin: 0;
  font-size: 17px;
  color: #1f2329;
}
.sa-detail-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 10px;
  background: #fafbfc;
  border: 1px solid #eef0f3;
  border-radius: 10px;
  padding: 12px;
}
.sa-detail-grid div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: #8a9099;
}
.sa-detail-grid b {
  color: #1f2329;
  font-size: 14px;
}
.sa-detail-block {
  margin-top: 14px;
}
.sa-detail-block h4 {
  margin: 0 0 6px;
  font-size: 13px;
  color: #344054;
}
.sa-detail-block p {
  margin: 0;
  font-size: 12px;
  color: #5a616b;
  line-height: 1.7;
}
.sa-detail-foot {
  margin: 16px 0 0;
  font-size: 11px;
  color: #8a9099;
}
</style>

<style scoped>
.sa-stream { padding: 12px 16px; border-radius: 10px; background: #eef2ff; color: #465580; font-size: 12px; line-height: 1.8; }
.sa-stream.live { background: #ebf8f3; color: #16785e; }
.sa-stream.stale, .sa-stream.auth { background: #fff1e5; color: #9b4c13; }
</style>
