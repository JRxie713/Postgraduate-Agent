<template>
  <div class="sa-page">
    <header class="sa-page-head">
      <div>
        <h2>择校 · 政策 · 实时热度</h2>
        <p>按预估分与偏好生成冲稳保方案，支持院校对比、政策订阅、院校关注与实时热度查看。</p>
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
      <RecommendPanel v-show="active === 'recommend'" :user-id="userId" @compare="onCompare" />
      <ComparePanel v-show="active === 'compare'" :user-id="userId" :preselect="compareTarget" />
      <PolicyPanel v-show="active === 'policy'" :user-id="userId" />
      <FocusPanel v-show="active === 'focus'" :user-id="userId" />
      <HeatPanel v-show="active === 'heat'" :admin-mode="adminMode" />
    </main>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import RecommendPanel from './panels/RecommendPanel.vue'
import ComparePanel from './panels/ComparePanel.vue'
import PolicyPanel from './panels/PolicyPanel.vue'
import FocusPanel from './panels/FocusPanel.vue'
import HeatPanel from './panels/HeatPanel.vue'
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
  { key: 'policy', label: '政策订阅' },
  { key: 'focus', label: '院校关注' },
  { key: 'heat', label: '热度看板' }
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
</style>
