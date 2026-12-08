<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import AssistantAvatar from './AssistantAvatar.vue'
import AssistantModeSelector from './AssistantModeSelector.vue'
import SessionList from './SessionList.vue'
import MessageList from './MessageList.vue'
import MessageComposer from './MessageComposer.vue'
import EncouragementCard from './EncouragementCard.vue'
import * as api from './api'

const preference = ref({ mode: 'TOP_STUDENT' })
const sessions = ref([])
const currentId = ref(null)
const messages = ref([])
const card = ref(null)
const loading = ref(false)
const error = ref('')
const failedContent = ref('')
const encouragementLoading = ref(false)
const encouragementUpdated = ref(false)
const lastProvider = ref('')
let streamController = null
let deltaFrame = null
let deltaBuffer = ''
const titles = { TOP_STUDENT: '学霸导学助手', GENTLE: '温柔陪学助手', STRICT: '严管学习教练' }
const subtitle = {
  TOP_STUDENT: '用方法把知识点真正学会',
  GENTLE: '不用急，我会一步步陪你想清楚',
  STRICT: '明确目标，立即执行，及时复盘'
}
const theme = computed(() => preference.value.mode)
const draftKey = computed(() => `${preference.value.mode}:${currentId.value || 'new'}`)
function result(res) {
  if (res?.code === 200) return res.data
  error.value = res?.message || '请求失败'
  return null
}
async function loadSessions() {
  const data = result(await api.listSessions())
  if (data) {
    sessions.value = data
    if (!currentId.value && data[0]) await select(data[0].id)
  }
}
async function select(id) {
  currentId.value = id
  const data = result(await api.listMessages(id))
  if (data) messages.value = data
}
// 第一次提问前，先创建聊天会话
async function newSession() {
  const data = result(await api.createSession())
  if (data) {
    sessions.value.unshift(data)
    await select(data.id)
  }
}
async function renameSession(id, title) {
  const data = result(await api.renameSession(id, title))
  if (data) {
    const index = sessions.value.findIndex((session) => session.id === id)
    if (index >= 0) sessions.value.splice(index, 1, data)
  }
}
async function remove(id) {
  if (!window.confirm('删除此会话及其消息？')) return
  if (result(await api.deleteSession(id)) !== null) {
    sessions.value = sessions.value.filter((s) => s.id !== id)
    if (currentId.value === id) {
      currentId.value = null
      messages.value = []
      if (sessions.value[0]) await select(sessions.value[0].id)
    }
  }
}
async function send(content) {
  if (loading.value) return // AI 回复中时不重复发送
  if (!currentId.value) await newSession()
  if (!currentId.value) return
  const sessionId = currentId.value
  const key = Date.now()
  // 先显示用户消息和空的 AI 气泡
  const pendingUser = {
    id: `pending-user-${key}`,
    sessionId,
    role: 'USER',
    content,
    pending: false
  }
  const pendingAssistant = {
    id: `pending-ai-${key}`,
    sessionId,
    role: 'ASSISTANT',
    content: '',
    pending: true
  }
  messages.value.push(pendingUser, pendingAssistant)
  loading.value = true
  error.value = ''
  failedContent.value = ''
  streamController = new AbortController()
  deltaBuffer = ''
  let timedOut = false
  const timeoutId = window.setTimeout(() => {
    timedOut = true
    streamController?.abort()
  }, 100_000)
  try {
    // 请求后端，并接收 AI 逐段返回的文字
    const data = await api.streamMessage(sessionId, content, {
      signal: streamController.signal,
      onDelta: (delta) => {
        deltaBuffer += delta
        if (deltaFrame !== null) return
        deltaFrame = window.requestAnimationFrame(() => {
          const item = messages.value.find((entry) => entry.id === pendingAssistant.id)
          if (item && deltaBuffer) item.content += deltaBuffer // 追加到 AI 气泡
          deltaBuffer = ''
          deltaFrame = null
        })
      }
    })
    clearDeltaFrame()
    const userIndex = messages.value.findIndex((item) => item.id === pendingUser.id)
    const assistantIndex = messages.value.findIndex((item) => item.id === pendingAssistant.id)
    // 用数据库保存后的正式消息替换临时消息
    if (userIndex >= 0) messages.value.splice(userIndex, 1, data.userMessage)
    if (assistantIndex >= 0) messages.value.splice(assistantIndex, 1, data.assistantMessage)
    lastProvider.value = data.aiProvider || ''
    await loadSessions()
  } catch (e) {
    clearDeltaFrame()
    await select(sessionId)
    if (timedOut) {
      error.value = '回答等待超时，请检查网络后重试。'
      failedContent.value = content
    } else if (e.name !== 'AbortError') {
      error.value = e.message || '回答生成失败，请稍后重试。'
      failedContent.value = content
    }
  } finally {
    window.clearTimeout(timeoutId)
    loading.value = false
    streamController = null
  }
}
function clearDeltaFrame() {
  if (deltaFrame !== null) window.cancelAnimationFrame(deltaFrame)
  deltaFrame = null
  deltaBuffer = ''
}
function stopGeneration() {
  clearDeltaFrame()
  streamController?.abort()
}
function retryFailed() {
  const content = failedContent.value
  if (content) send(content)
}
async function removeMessage(messageId) {
  if (!window.confirm('删除这条消息？')) return
  const data = result(await api.deleteMessage(currentId.value, messageId))
  if (data !== null) messages.value = messages.value.filter((item) => item.id !== messageId)
}
async function changeMode(mode) {
  if (mode === preference.value.mode) return
  stopGeneration()
  const previousMode = preference.value.mode
  preference.value.mode = mode
  const data = result(await api.updatePreference(preference.value))
  if (!data) {
    preference.value.mode = previousMode
    return
  }
  preference.value = data
  currentId.value = null
  messages.value = []
  sessions.value = []
  lastProvider.value = ''
  await Promise.all([loadSessions(), encouragement()])
}
async function encouragement(showFeedback = false) {
  if (encouragementLoading.value) return
  encouragementLoading.value = true
  if (showFeedback) encouragementUpdated.value = false
  try {
    const data = result(await api.getEncouragement())
    if (data) {
      card.value = data
      if (showFeedback) encouragementUpdated.value = true
    }
  } finally {
    encouragementLoading.value = false
  }
}
onMounted(async () => {
  const data = result(await api.getPreference())
  if (data) preference.value = data
  await Promise.all([loadSessions(), encouragement()])
})
onUnmounted(stopGeneration)
</script>
<template>
  <section class="assistant-page" :class="theme">
    <header>
      <AssistantAvatar :mode="preference.mode" />
      <div>
        <h2>{{ titles[preference.mode] }}</h2>
        <p>{{ subtitle[preference.mode] }}</p>
        <span v-if="lastProvider" class="provider"
          >本次回答：{{ lastProvider === 'DEEPSEEK' ? 'DeepSeek API' : '本地 Mock 降级' }}</span
        >
      </div>
    </header>
    <AssistantModeSelector :model-value="preference.mode" @update:model-value="changeMode" />
    <div class="layout">
      <SessionList
        :sessions="sessions"
        :current-id="currentId"
        @create="newSession"
        @select="select"
        @remove="remove"
        @rename="renameSession"
      />
      <main>
        <MessageList
          v-if="currentId"
          :messages="messages"
          :streaming="loading"
          @resend="send"
          @followup="send"
          @delete="removeMessage"
        />
        <div v-else class="empty">选择或新建一个会话，开始你的学习提问。</div>
        <MessageComposer
          :disabled="loading"
          :streaming="loading"
          :draft-key="draftKey"
          @send="send"
          @stop="stopGeneration"
        />
      </main>
      <div class="side">
        <EncouragementCard
          :card="card"
          :loading="encouragementLoading"
          :updated="encouragementUpdated"
          @refresh="encouragement(true)"
        />
      </div>
    </div>
    <div v-if="error" class="error">
      <span>{{ error }}</span><button v-if="failedContent" type="button" @click="retryFailed">
        重新发送
      </button>
    </div>
  </section>
</template>
<style scoped>
.assistant-page {
  --accent: #496fe4;
  color: #30405d;
}
.assistant-page.GENTLE {
  --accent: #d77caa;
}
.assistant-page.STRICT {
  --accent: #df7237;
}
.assistant-page header {
  display: flex;
  align-items: center;
  gap: 15px;
  margin-bottom: 14px;
}
.assistant-page h2 {
  margin: 0;
  font-size: 20px;
}
.assistant-page header p {
  margin: 5px 0;
  color: #78859b;
  font-size: 13px;
}
.provider {
  display: inline-block;
  padding: 2px 7px;
  border-radius: 999px;
  background: #eaf5ee;
  color: #237a45;
  font-size: 10px;
}
.layout {
  display: grid;
  grid-template-columns: 205px minmax(0, 1fr) 185px;
  height: clamp(520px, calc(100vh - 360px), 680px);
  min-height: 0;
  margin-top: 12px;
  border: 1px solid #e2e9f4;
  border-radius: 14px;
  overflow: hidden;
  background: #fff;
}
.layout main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}
.layout :deep(aside),
.side {
  min-height: 0;
  overflow-y: auto;
}
.side {
  padding: 12px;
  border-left: 1px solid #e7edf6;
  background: #fbfcff;
}
.side small {
  display: block;
  margin-top: 14px;
  line-height: 1.5;
  color: #8691a6;
}
.empty {
  flex: 1;
  display: grid;
  place-items: center;
  background: #f8faff;
  color: #8793a8;
}
.error {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 8px 0;
  color: #c43b4e;
  font-size: 13px;
}
.error button {
  padding: 4px 9px;
  border: 1px solid #e5a5ae;
  border-radius: 6px;
  background: #fff;
  color: #b52e42;
  cursor: pointer;
}
@media (max-width: 800px) {
  .layout {
    grid-template-columns: 180px minmax(0, 1fr);
    height: 560px;
  }
  .side {
    display: none;
  }
  .assistant-page header {
    align-items: flex-start;
  }
}
</style>
<style scoped>
.assistant-page {
  color: var(--color-text);
}
.assistant-page header {
  gap: 20px;
  margin-bottom: 20px;
  padding: 20px 24px;
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
  background: var(--color-surface);
  box-shadow: var(--shadow-sm);
}
.assistant-page h2 {
  font-size: var(--text-xl);
}
.assistant-page header p {
  color: var(--color-text-muted);
  font-size: var(--text-base);
}
.assistant-page :deep(.avatar) {
  width: 76px;
  color: var(--color-text);
}
.assistant-page :deep(.face) {
  width: 54px;
  height: 54px;
  font-size: 21px;
  background: var(--color-primary);
  box-shadow: none;
}
.assistant-page :deep(.avatar strong) {
  margin-top: 5px;
  font-size: 13px;
}
.assistant-page :deep(.avatar span) {
  color: var(--color-text-muted);
  font-size: 11px;
}
.assistant-page :deep(.modes) {
  gap: 8px;
}
.assistant-page :deep(.modes button) {
  min-height: 56px;
  border-color: var(--color-line);
  background: var(--color-surface);
  color: var(--color-text-muted);
}
.assistant-page :deep(.modes button.active) {
  border-color: var(--color-primary-line);
  background: var(--color-primary-soft);
  color: var(--color-primary);
}
.layout {
  margin-top: 16px;
  border-color: var(--color-line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
}
.layout :deep(aside),
.side {
  background: var(--color-surface);
  border-color: var(--color-line);
}
.layout :deep(.new),
.layout :deep(form button:not(.stop)) {
  background: var(--color-primary);
}
.layout :deep(.session.active) {
  background: var(--color-primary-soft);
  color: var(--color-primary);
}
.layout :deep(.search),
.layout :deep(textarea) {
  border-color: var(--color-line-strong);
}
.layout :deep(.search:focus),
.layout :deep(textarea:focus) {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: var(--ring);
}
.layout :deep(.messages),
.empty {
  background: var(--color-surface-sub);
}
.layout :deep(.user .bubble) {
  background: var(--color-primary);
}
.layout :deep(.card) {
  background: var(--color-primary-soft);
  color: var(--brand-700);
}
.layout :deep(.quick-prompts button) {
  border-color: var(--color-primary-line);
  background: var(--color-surface);
  color: var(--color-primary);
}
@media (max-width: 600px) {
  .assistant-page header {
    padding: 16px;
  }
  .layout {
    grid-template-columns: 135px minmax(0, 1fr);
  }
}
.assistant-page {
  height: calc(100dvh - var(--topbar-h) - 56px);
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.assistant-page header {
  flex: none;
  padding: 10px 18px;
  margin-bottom: 10px;
  gap: 14px;
}
.assistant-page h2 {
  font-size: 18px;
}
.assistant-page header p {
  margin: 4px 0 0;
  font-size: 13px;
}
.assistant-page :deep(.avatar) {
  width: 54px;
}
.assistant-page :deep(.face) {
  width: 40px;
  height: 40px;
  font-size: 16px;
}
.assistant-page :deep(.avatar strong) {
  font-size: 12px;
  line-height: 1.2;
}
.assistant-page :deep(.avatar span) {
  font-size: 10px;
  line-height: 1.2;
}
.assistant-page :deep(.modes) {
  flex: none;
}
.assistant-page :deep(.modes button) {
  min-height: 46px;
  padding: 5px;
  font-size: 13px;
}
.layout {
  flex: 1 1 0;
  height: auto;
  min-height: 0;
  margin-top: 10px;
}
.layout :deep(.bubble) {
  font-size: 13px;
  line-height: 1.55;
}
.layout :deep(.messages) {
  padding: 14px;
}
.layout :deep(.card span) {
  font-size: 14px;
}
.layout :deep(.card p) {
  font-size: 12px;
}
.layout :deep(form) {
  flex: none;
}
@media (max-height: 500px) {
  .assistant-page {
    height: auto;
    min-height: 440px;
  }
  .layout {
    min-height: 300px;
  }
}
</style>
