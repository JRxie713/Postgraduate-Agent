<script setup>
import { nextTick, ref, watch } from 'vue'
import RichMessageContent from './RichMessageContent.vue'

const props = defineProps({ messages: Array, streaming: Boolean })
const emit = defineEmits(['resend', 'delete', 'followup'])
const box = ref()
const quickPrompts = [
  { label: '换种讲法', content: '请换一种更简单、更直观的方式讲解刚才的内容。' },
  { label: '举个例子', content: '请结合刚才的内容，再举一个具体例子帮助我理解。' },
  { label: '出一道练习', content: '请根据刚才讲解的知识点出一道简短练习题，先不要公布答案。' },
  { label: '检查理解', content: '请通过一个简短问题检查我是否真正理解了刚才的内容。' }
]

watch(
  () => [props.messages?.length, props.messages?.at(-1)?.content?.length],
  async () => {
    await nextTick()
    box.value?.scrollTo({
      top: box.value.scrollHeight,
      behavior: props.streaming ? 'auto' : 'smooth'
    })
  }
)
function copy(message) {
  navigator.clipboard?.writeText(message.content)
}
function previousQuestion(index) {
  for (let i = index - 1; i >= 0; i -= 1)
    if (props.messages[i].role === 'USER') return props.messages[i].content
  return ''
}
function regenerate(index) {
  const text = previousQuestion(index)
  if (text) emit('resend', text)
}
function edit(message) {
  const text = window.prompt('修改问题后重新发送', message.content)
  if (text?.trim()) emit('resend', text.trim())
}
function isLatestAssistant(index) {
  return props.messages.slice(index + 1).every((message) => message.role !== 'ASSISTANT')
}
</script>

<template>
  <div ref="box" class="messages">
    <div
      v-for="(message, index) in messages"
      :key="message.id"
      :class="['message', message.role === 'USER' ? 'user' : 'assistant']"
    >
      <label>{{ message.role === 'USER' ? '我' : 'AI 助教' }}</label>
      <div class="bubble">
        <template v-if="message.pending"
          ><span class="stream-text">{{ message.content }}</span
          ><span class="typing-cursor"></span
        ></template>
        <RichMessageContent v-else :content="message.content" />
      </div>
      <div v-if="!message.pending" class="actions">
        <template v-if="message.role === 'ASSISTANT'">
          <button type="button" @click="copy(message)">复制</button>
          <button type="button" @click="regenerate(index)">重新生成</button>
        </template>
        <button v-else type="button" @click="edit(message)">修改后再问</button>
        <button type="button" class="danger" @click="$emit('delete', message.id)">删除</button>
      </div>
      <div
        v-if="message.role === 'ASSISTANT' && !message.pending && isLatestAssistant(index)"
        class="quick-prompts"
      >
        <button
          v-for="prompt in quickPrompts"
          :key="prompt.label"
          type="button"
          :disabled="streaming"
          @click="$emit('followup', prompt.content)"
        >
          {{ prompt.label }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.messages {
  flex: 1;
  min-height: 0;
  overflow-x: hidden;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 18px;
  background: #f8faff;
  scrollbar-gutter: stable;
}
.message {
  max-width: 86%;
  margin-bottom: 14px;
}
.message.user {
  margin-left: auto;
  text-align: right;
}
.message label {
  font-size: 11px;
  color: #8894a9;
}
.bubble {
  margin-top: 4px;
  padding: 10px 12px;
  border-radius: 12px;
  background: #fff;
  overflow-wrap: anywhere;
  text-align: left;
  font-size: 14px;
  line-height: 1.65;
  color: #3f4d66;
  box-shadow: 0 2px 8px #26416b10;
}
.stream-text {
  white-space: pre-wrap;
}
.user .bubble {
  background: #4e75e8;
  color: #fff;
}
.actions {
  display: flex;
  align-items: center;
  gap: 4px;
  min-height: 24px;
  margin-top: 3px;
}
.user .actions {
  justify-content: flex-end;
}
.actions button {
  padding: 2px 5px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: #6b7fa8;
  font-size: 11px;
  cursor: pointer;
}
.actions button:hover {
  background: #e8efff;
  color: #315fc4;
}
.actions button.danger:hover {
  background: #fff0f0;
  color: #c44242;
}
.quick-prompts {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}
.quick-prompts button {
  padding: 4px 8px;
  border: 1px solid #cddafa;
  border-radius: 999px;
  background: #f6f8ff;
  color: #4669bd;
  font-size: 11px;
  cursor: pointer;
}
.quick-prompts button:hover {
  border-color: #7192e5;
  background: #eaf0ff;
}
.quick-prompts button:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}
.typing-cursor {
  display: inline-block;
  width: 6px;
  height: 15px;
  margin-left: 3px;
  vertical-align: -2px;
  background: #5579df;
  animation: blink 0.8s infinite;
}
.user :deep(.rich-content code) {
  background: #6686e7;
  color: #fff;
}
@keyframes blink {
  50% {
    opacity: 0;
  }
}
</style>
