<template>
  <div class="sa-policy">
    <div class="sa-card">
      <div class="sa-card-head">
        <div>
          <h3>政策订阅</h3>
          <p class="sa-hint">按政策类型、院校或地区订阅；订阅关系存 school_subscription，列表复用现有 policy_notice。</p>
        </div>
        <span class="sa-stamp">共 {{ policies.length }} 条政策</span>
      </div>

      <div class="sa-toolbar">
        <div class="sa-tabs">
          <button v-for="type in types" :key="type.value"
                  :class="['sa-tab', { active: activeType === type.value }]"
                  @click="switchType(type.value)">{{ type.label }}</button>
        </div>
        <div class="sa-sub-form">
          <select v-model="subForm.subscribeType">
            <option value="POLICY_TYPE">政策类型</option>
            <option value="SCHOOL">院校</option>
            <option value="REGION">地区</option>
          </select>
          <input v-model.trim="subForm.targetKey" placeholder="如 招生 / 四川大学 / 四川" />
          <button class="sa-btn sa-btn-primary" @click="doSubscribe">订阅</button>
        </div>
      </div>

      <p v-if="message" class="sa-message">{{ message }}</p>

      <ul class="sa-policy-list">
        <li v-for="policy in policies" :key="policy.id" class="sa-policy-item">
          <div class="sa-policy-main" @click="clickPolicy(policy)">
            <h4>{{ policy.title }}</h4>
            <div class="sa-policy-meta">
              <span class="sa-type">{{ policy.noticeType || '未分类' }}</span>
              <span>{{ policy.noticeSource }}</span>
              <span>{{ formatTime(policy.effectTime) }}</span>
            </div>
            <p v-if="policy.subTags" class="sa-tags">{{ policy.subTags }}</p>
          </div>
          <div class="sa-policy-actions">
            <span v-if="isSubscribedType(policy.noticeType)" class="sa-badge">已订阅该类型</span>
            <button class="sa-btn" @click="subscribeType(policy.noticeType)">订阅类型</button>
          </div>
        </li>
        <li v-if="!policies.length" class="sa-empty">暂无政策数据，请先导入 policy_notice 表</li>
      </ul>
    </div>

    <div class="sa-card">
      <div class="sa-card-head">
        <h3>我的订阅</h3>
        <span class="sa-stamp">{{ subscriptions.length }} 条</span>
      </div>
      <div class="sa-sub-list">
        <div v-for="item in subscriptions" :key="item.id" class="sa-sub-item">
          <div>
            <span class="sa-sub-type">{{ typeLabel(item.subscribeType) }}</span>
            <b>{{ item.targetKey }}</b>
            <em v-if="item.noticeType">（{{ item.noticeType }}）</em>
          </div>
          <button class="sa-btn" @click="doUnsubscribe(item.id)">取消</button>
        </div>
        <p v-if="!subscriptions.length" class="sa-empty">还没有订阅，点击上方「订阅类型」快速建立订阅</p>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { mySubscriptions, policyList, subscribe, unsubscribe } from '../api'
import { track } from '../track'

const props = defineProps({
  userId: { type: [Number, String], default: null }
})

const types = [
  { label: '全部', value: '' },
  { label: '招生', value: '招生' },
  { label: '考试', value: '考试' },
  { label: '政策', value: '政策' },
  { label: '院校', value: '院校' }
]

const activeType = ref('')
const policies = ref([])
const subscriptions = ref([])
const message = ref('')
const subForm = reactive({ subscribeType: 'POLICY_TYPE', targetKey: '' })

onMounted(async () => {
  await loadPolicies()
  await loadSubscriptions()
})

async function loadPolicies() {
  const res = await policyList(activeType.value)
  if (res.code === 200) {
    policies.value = res.data || []
  }
}

async function loadSubscriptions() {
  if (!props.userId) {
    return
  }
  const res = await mySubscriptions(props.userId)
  if (res.code === 200) {
    subscriptions.value = res.data || []
  }
}

function switchType(value) {
  activeType.value = value
  loadPolicies()
}

function clickPolicy(policy) {
  track(props.userId, 'POLICY_CLICK', { majorName: null, page: 'policy' }, 'policy')
  message.value = `已记录政策点击：${policy.title}`
}

function subscribeType(noticeType) {
  if (!noticeType) {
    return
  }
  subForm.subscribeType = 'POLICY_TYPE'
  subForm.targetKey = noticeType
  doSubscribe()
}

async function doSubscribe() {
  if (!props.userId) {
    message.value = '请先登录后再订阅'
    return
  }
  if (!subForm.targetKey) {
    message.value = '请填写订阅目标'
    return
  }
  const res = await subscribe({
    userId: props.userId,
    subscribeType: subForm.subscribeType,
    targetKey: subForm.targetKey,
    noticeType: subForm.subscribeType === 'POLICY_TYPE' ? subForm.targetKey : null
  })
  if (res.code === 200) {
    message.value = `订阅成功：${subForm.targetKey}`
    subForm.targetKey = ''
    loadSubscriptions()
  } else {
    message.value = res.message || '订阅失败'
  }
}

async function doUnsubscribe(id) {
  const res = await unsubscribe(id, props.userId)
  if (res.code === 200) {
    message.value = '已取消订阅'
    loadSubscriptions()
  } else {
    message.value = res.message || '取消失败'
  }
}

function isSubscribedType(noticeType) {
  if (!noticeType) {
    return false
  }
  return subscriptions.value.some((item) =>
    item.subscribeType === 'POLICY_TYPE' && item.targetKey === noticeType)
}

function typeLabel(type) {
  return { SCHOOL: '院校', REGION: '地区', POLICY_TYPE: '政策类型' }[type] || type
}

function formatTime(value) {
  if (!value) {
    return '—'
  }
  return String(value).replace('T', ' ').slice(0, 16)
}
</script>

<style scoped>
.sa-policy {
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
}
.sa-toolbar {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
}
.sa-tabs {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.sa-tab {
  height: 30px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid #e6e8eb;
  background: #fff;
  font-size: 12px;
  color: #5a616b;
  cursor: pointer;
}
.sa-tab.active {
  background: #eff4ff;
  border-color: #b9cdff;
  color: #1849a9;
}
.sa-sub-form {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.sa-sub-form select,
.sa-sub-form input {
  height: 30px;
  border: 1px solid #dcdfe3;
  border-radius: 8px;
  padding: 0 8px;
  font-size: 12px;
  background: #fff;
}
.sa-sub-form input {
  min-width: 180px;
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
.sa-btn-primary {
  background: #2563eb;
  border-color: #2563eb;
  color: #fff;
}
.sa-message {
  font-size: 12px;
  color: #067647;
  margin: 10px 0 0;
}
.sa-policy-list {
  list-style: none;
  margin: 12px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.sa-policy-item {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  border: 1px solid #eef0f3;
  border-radius: 10px;
  padding: 12px 14px;
}
.sa-policy-main {
  cursor: pointer;
  flex: 1;
}
.sa-policy-main h4 {
  margin: 0;
  font-size: 13px;
  color: #1f2329;
  line-height: 1.5;
}
.sa-policy-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 6px;
  font-size: 11px;
  color: #8a9099;
}
.sa-type {
  color: #1849a9;
  background: #eff4ff;
  border-radius: 999px;
  padding: 1px 8px;
}
.sa-tags {
  margin: 6px 0 0;
  font-size: 11px;
  color: #5a616b;
}
.sa-policy-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  white-space: nowrap;
}
.sa-badge {
  font-size: 11px;
  color: #067647;
  background: #edf7ed;
  border-radius: 6px;
  padding: 2px 6px;
}
.sa-sub-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 10px;
}
.sa-sub-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  border: 1px solid #eef0f3;
  border-radius: 8px;
  padding: 8px 12px;
  font-size: 12px;
}
.sa-sub-type {
  color: #1849a9;
  background: #eff4ff;
  border-radius: 6px;
  padding: 1px 6px;
  margin-right: 8px;
}
.sa-sub-item em {
  font-style: normal;
  color: #8a9099;
}
.sa-empty {
  font-size: 12px;
  color: #8a9099;
}
</style>
