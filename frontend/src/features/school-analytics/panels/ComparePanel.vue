<template>
  <div class="sa-compare">
    <div class="sa-card">
      <div class="sa-card-head">
        <div>
          <h3>院校横向对比</h3>
          <p class="sa-hint">选择感兴趣的院校，比较招生信息、复试分数线与院校热度。</p>
        </div>
        <span class="sa-stamp">已选 {{ selected.length }} / 6</span>
      </div>

      <div class="sa-filters">
        <input v-model.trim="keyword" placeholder="搜索院校名称" />
        <select v-model="compareMajor">
          <option value="">对比专业：各校第一条</option>
          <option v-for="m in majorOptions" :key="m" :value="m">{{ m }}</option>
        </select>
        <button class="sa-btn sa-btn-primary" :disabled="loading || !selected.length" @click="doCompare">
          {{ loading ? '对比中…' : '开始对比' }}
        </button>
        <button class="sa-btn" :disabled="!selected.length" @click="selected = []">清空</button>
      </div>

      <p v-if="error" class="sa-error">{{ error }}</p>

      <div class="sa-picker">
        <label v-for="option in filteredOptions" :key="`${option.school}-${option.major}`" class="sa-pick" :class="{ selected: selected.includes(option.school) }">
          <input type="checkbox" :value="option.school" :checked="selected.includes(option.school)"
                 @change="toggle(option.school)" />
          <span class="sa-pick-info"><strong>{{ option.school }}</strong><em>{{ option.schoolLevel }} · {{ option.region }} · {{ option.major }}</em></span>
        </label>
        <p v-if="!filteredOptions.length" class="sa-empty">没有匹配的院校</p>
      </div>
    </div>

    <div v-if="rows.length" class="sa-card">
      <h3>对比结果</h3>
      <div class="sa-table">
        <div class="sa-row sa-row-head">
          <div class="sa-cell sa-cell-label">维度</div>
          <div v-for="row in rows" :key="row.id" class="sa-cell">
            <strong>{{ row.school }}</strong>
            <span class="sa-level">{{ row.schoolLevel }}</span>
          </div>
        </div>
        <div v-for="dim in dimensions" :key="dim.key" class="sa-row">
          <div class="sa-cell sa-cell-label">{{ dim.label }}</div>
          <div v-for="row in rows" :key="`${dim.key}-${row.id}`" class="sa-cell">
            <template v-if="dim.key === 'riskTags'">
              <span v-for="tag in row.riskTags" :key="tag" class="sa-risk-tag">{{ tag }}</span>
            </template>
            <template v-else-if="dim.key === 'heatScore'">
              <b class="sa-heat">{{ row.heatScore }}</b>
            </template>
            <template v-else-if="dim.key === 'scoreLine'">
              {{ row.scoreLine ?? '—' }}
              <i class="sa-mini-bar"><b :style="{ width: barWidth(row.scoreLine) }"></b></i>
            </template>
            <template v-else>
              {{ format(row[dim.key]) }}
            </template>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { compareSchools, schoolOptions } from '../api'
import { track } from '../track'

const props = defineProps({
  userId: { type: [Number, String], default: null },
  preselect: { type: String, default: '' }
})

const options = ref([])
const keyword = ref('')
const compareMajor = ref('')
const selected = ref([])
const rows = ref([])
const loading = ref(false)
const error = ref('')

const dimensions = [
  { key: 'major', label: '专业' },
  { key: 'region', label: '地区' },
  { key: 'scoreLine', label: '往年复试线' },
  { key: 'ratio', label: '报录比' },
  { key: 'enrollNum', label: '招生人数' },
  { key: 'examSubjects', label: '考试科目' },
  { key: 'heatScore', label: '今日热度' },
  { key: 'riskTags', label: '风险标签' }
]

const majorOptions = computed(() => {
  const set = new Set(options.value.map((item) => item.major).filter(Boolean))
  return Array.from(set)
})

const filteredOptions = computed(() => {
  const list = options.value.filter((item) => !compareMajor.value || item.major === compareMajor.value)
  if (!keyword.value) {
    return list
  }
  return list.filter((item) => item.school.includes(keyword.value))
})

onMounted(async () => {
  const res = await schoolOptions()
  if (res.code === 200) {
    options.value = res.data || []
  }
  if (props.preselect) {
    selected.value = Array.from(new Set([props.preselect]))
    doCompare()
  }
})

watch(() => props.preselect, (name) => {
  if (name && !selected.value.includes(name) && selected.value.length < 6) {
    selected.value = [...selected.value, name]
  }
})

function toggle(school) {
  if (selected.value.includes(school)) {
    selected.value = selected.value.filter((item) => item !== school)
    return
  }
  if (selected.value.length >= 6) {
    error.value = '最多对比 6 所院校'
    return
  }
  error.value = ''
  selected.value = [...selected.value, school]
}

async function doCompare() {
  if (!selected.value.length) {
    return
  }
  loading.value = true
  error.value = ''
  selected.value.forEach((name) => track(props.userId, 'COMPARE', { schoolName: name, page: 'compare' }))
  try {
    const res = await compareSchools({
      userId: props.userId,
      schoolNames: selected.value,
      major: compareMajor.value || null
    })
    if (res.code === 200) {
      rows.value = res.data || []
    } else {
      error.value = res.message || '对比失败'
    }
  } catch {
    error.value = '请求异常，请确认后端已启动'
  } finally {
    loading.value = false
  }
}

function format(value) {
  if (value === null || value === undefined || value === '') {
    return '—'
  }
  return value
}

function barWidth(scoreLine) {
  if (!scoreLine) {
    return '0%'
  }
  return `${Math.min(100, Math.round((Number(scoreLine) / 450) * 100))}%`
}
</script>

<style scoped>
.sa-compare {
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
.sa-card > h3 {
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
}
.sa-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 12px;
}
.sa-filters input,
.sa-filters select {
  height: 34px;
  border: 1px solid #dcdfe3;
  border-radius: 8px;
  padding: 0 10px;
  font-size: 13px;
  background: #fff;
  min-width: 180px;
}
.sa-btn {
  height: 34px;
  padding: 0 14px;
  border-radius: 8px;
  border: 1px solid #dcdfe3;
  background: #f7f8fa;
  font-size: 13px;
  cursor: pointer;
}
.sa-btn-primary {
  background: #2563eb;
  border-color: #2563eb;
  color: #fff;
}
.sa-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
.sa-error {
  color: #d92d20;
  font-size: 13px;
  margin: 0 0 8px;
}
.sa-picker {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 6px 12px;
  max-height: 400px;
  overflow: auto;
  overscroll-behavior: contain;
  border-top: 1px dashed #e6e8eb;
  padding-top: 10px;
}
.sa-pick {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #1f2329;
  padding: 4px 0;
  cursor: pointer;
}
.sa-pick em {
  font-style: normal;
  color: #8a9099;
  font-size: 11px;
}
.sa-empty {
  font-size: 12px;
  color: #8a9099;
}
.sa-table {
  margin-top: 12px;
  border: 1px solid #e6e8eb;
  border-radius: 10px;
  overflow: hidden;
}
.sa-row {
  display: grid;
  grid-template-columns: 120px repeat(auto-fit, minmax(140px, 1fr));
  border-top: 1px solid #f0f2f5;
}
.sa-row:first-child {
  border-top: none;
}
.sa-row-head {
  background: #fafbfc;
}
.sa-cell {
  padding: 10px 12px;
  font-size: 12px;
  color: #475467;
  border-left: 1px solid #f0f2f5;
  word-break: break-word;
}
.sa-cell:first-child {
  border-left: none;
}
.sa-cell-label {
  color: #8a9099;
  background: #fbfcfd;
}
.sa-cell strong {
  display: block;
  color: #1f2329;
  font-size: 13px;
}
.sa-level {
  display: inline-block;
  margin-top: 4px;
  font-size: 11px;
  color: #1849a9;
  background: #eff4ff;
  border-radius: 999px;
  padding: 1px 8px;
}
.sa-risk-tag {
  display: inline-block;
  margin: 2px 4px 2px 0;
  font-size: 11px;
  color: #b42318;
  background: #fff1f0;
  border-radius: 6px;
  padding: 2px 6px;
}
.sa-heat {
  color: #b45309;
}
.sa-mini-bar {
  display: block;
  height: 4px;
  border-radius: 999px;
  background: #eceff3;
  margin-top: 4px;
  overflow: hidden;
}
.sa-mini-bar b {
  display: block;
  height: 100%;
  background: #2563eb;
}
.sa-card-head { align-items: center; margin-bottom: 20px; }
.sa-card-head h3, .sa-card > h3 { font-size: 18px; color: var(--color-text); }
.sa-hint { margin-top: 7px; font-size: 13px; color: var(--color-text-muted); }
.sa-stamp { flex: none; padding: 6px 10px; border-radius: var(--radius-pill); background: var(--color-primary-soft); color: var(--color-primary); font-weight: 600; }
.sa-filters { gap: 10px; margin-bottom: 18px; }
.sa-filters input, .sa-filters select, .sa-btn { height: 40px; border-color: var(--color-line-strong); }
.sa-filters input { flex: 1 1 200px; }
.sa-filters select { flex: 1 1 200px; }
.sa-picker { grid-template-columns: repeat(auto-fill, minmax(min(100%, 225px), 1fr)); gap: 10px; max-height: 460px; padding: 16px 2px 2px; border-top: 1px solid var(--color-line); }
.sa-pick { min-width: 0; padding: 12px; gap: 10px; align-items: flex-start; border: 1px solid var(--color-line); border-radius: var(--radius-md); background: var(--color-surface-sub); transition: border-color var(--dur), background var(--dur); }
.sa-pick:hover { border-color: var(--color-primary-line); background: var(--color-surface); }
.sa-pick.selected { border-color: var(--color-primary-line); background: var(--color-primary-soft); }
.sa-pick input { flex: none; margin: 3px 0 0; accent-color: var(--color-primary); }
.sa-pick-info { min-width: 0; display: flex; flex-direction: column; gap: 5px; }
.sa-pick-info strong { font-size: 13px; line-height: 1.4; color: var(--color-text); }
.sa-pick em { font-size: 11px; line-height: 1.5; overflow-wrap: anywhere; color: var(--color-text-muted); }
</style>
