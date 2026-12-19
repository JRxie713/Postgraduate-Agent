﻿<template>
  <div class="sa-page">
    <header class="sa-page-head">
      <div>
        <h2>择校 · 实时热度</h2>
        <p>按预估分与偏好生成冲稳保方案，支持院校对比、院校关注与实时热度查看；政策订阅见左侧「政策资讯」。</p>
      </div>
      <div class="sa-user">
        <span v-if="!userId" class="sa-warn">未获取到登录用户，埋点不会上报</span>
        <span v-else-if="adminMode">当前用户 ID：{{ userId }}</span>
      </div>
    </header>

    <nav class="sa-tabs">
      <button v-for="tab in tabs" :key="tab.key"
              :class="['sa-tab', { active: active === tab.key }]"
              @click="switchTab(tab.key)">
        {{ tab.label }}
      </button>
    </nav>

    <main class="sa-body">
      <RecommendPanel v-if="active === 'recommend'" :active="true" :user-id="userId" @compare="onCompare" />
      <ComparePanel v-else-if="active === 'compare'" :user-id="userId" :preselect="compareTarget" />
      <FocusPanel v-else-if="active === 'focus'" :user-id="userId" />
      <HeatPanel v-else-if="active === 'heat'" :admin-mode="adminMode" @open-pipeline="switchTab('pipeline')" />
      <PipelinePanel v-else-if="active === 'pipeline'" />
    </main>
  </div>
</template>

<script setup>
import { defineAsyncComponent, onBeforeUnmount, onMounted, ref } from 'vue'

// 只挂载当前面板，避免隐藏面板提前请求数据、启动定时器和创建 DOM。
const RecommendPanel = defineAsyncComponent(() => import('./panels/RecommendPanel.vue'))
const ComparePanel = defineAsyncComponent(() => import('./panels/ComparePanel.vue'))
const FocusPanel = defineAsyncComponent(() => import('./panels/FocusPanel.vue'))
const HeatPanel = defineAsyncComponent(() => import('./panels/HeatPanel.vue'))
const PipelinePanel = defineAsyncComponent(() => import('./panels/PipelinePanel.vue'))
import { trackStayOnLeave } from './track'

const props = defineProps({
  userId: { type: [Number, String], default: null },
  initialTab: { type: String, default: 'recommend' },
  // 管理员可见埋点开关与 Kafka 链路状态；学生端只展示热度数据
  adminMode: { type: Boolean, default: false }
})

const tabs = [
  { key: 'recommend', label: '择校推荐' },
  { key: 'compare', label: '院校对比' },
  { key: 'focus', label: '院校关注' },
  { key: 'heat', label: '热度看板' },
  // 放在最后而不是新开菜单：它解释的是热度数据「怎么算出来的」，属于择校的一部分
  { key: 'pipeline', label: '运行链路' }
]

const active = ref(props.initialTab || 'recommend')
const compareTarget = ref('')
const pageStartedAt = ref(0)

onMounted(() => {
  pageStartedAt.value = Date.now()
})

onBeforeUnmount(() => {
  if (pageStartedAt.value) {
    trackStayOnLeave(props.userId, Date.now() - pageStartedAt.value, '', 'school-analytics-page')
  }
})

function switchTab(key) {
  active.value = key
}

function onCompare(school) {
  compareTarget.value = school
  active.value = 'compare'
}
</script>

<style scoped>
.sa-page {
  padding: 18px 20px 28px;
  background: #f7f8fa;
  min-height: 100%;
}
.sa-page-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 14px;
}
.sa-page-head h2 {
  margin: 0 0 6px;
  font-size: 18px;
  color: #1f2329;
}
.sa-page-head p {
  margin: 0;
  font-size: 12px;
  color: #8a9099;
  line-height: 1.6;
  max-width: 760px;
}
.sa-user {
  font-size: 12px;
  color: #5a616b;
  white-space: nowrap;
}
.sa-warn {
  color: #b45309;
}
.sa-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}
.sa-tab {
  height: 32px;
  padding: 0 16px;
  border-radius: 999px;
  border: 1px solid #e6e8eb;
  background: #fff;
  font-size: 13px;
  color: #5a616b;
  cursor: pointer;
}
.sa-tab.active {
  background: #2563eb;
  border-color: #2563eb;
  color: #fff;
}
.sa-body {
  display: block;
}
.sa-page { padding: 0; background: transparent; color: var(--color-text); }
.sa-page-head { margin-bottom: 24px; }
.sa-page-head h2 { margin-bottom: 8px; font-size: var(--text-2xl); color: var(--color-text); }
.sa-page-head p { font-size: var(--text-base); color: var(--color-text-muted); }
.sa-tabs { gap: 6px; padding: 5px; margin-bottom: 20px; width: fit-content; max-width: 100%; border: 1px solid var(--color-line); border-radius: var(--radius-lg); background: var(--color-surface); box-shadow: var(--shadow-xs); }
.sa-tab { height: 38px; border: 0; border-radius: var(--radius-md); color: var(--color-text-muted); font-weight: 500; }
.sa-tab:hover { background: var(--color-surface-hover); color: var(--color-text); }
.sa-tab.active { background: var(--color-primary-soft); color: var(--color-primary); font-weight: 600; }
.sa-page :deep(.sa-card) { border-color: var(--color-line); border-radius: var(--radius-lg); box-shadow: var(--shadow-sm); padding: 24px; }
.sa-page :deep(.sa-card h3) { color: var(--color-text); }
.sa-page :deep(.sa-btn-primary) { background: var(--color-primary); border-color: var(--color-primary); color: white; }
.sa-page :deep(.sa-btn-primary:hover) { background: var(--color-primary-hover); }
.sa-page :deep(input:focus), .sa-page :deep(select:focus) { outline: none; border-color: var(--color-primary); box-shadow: var(--ring); }
@media (max-width: 600px) { .sa-page-head { flex-wrap: wrap; } .sa-tabs { width: 100%; } .sa-page :deep(.sa-card) { padding: 16px; } }
</style>
