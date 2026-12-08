<script setup>
import { ref, watch } from 'vue'
const props = defineProps({
  disabled: Boolean,
  streaming: Boolean,
  draftKey: { type: String, default: 'new' }
})
const emit = defineEmits(['send', 'stop'])
const value = ref('')
const storageKey = () => `assistant-draft:${props.draftKey}`

watch(
  () => props.draftKey,
  () => {
    try {
      value.value = localStorage.getItem(storageKey()) || ''
    } catch {
      value.value = ''
    }
  },
  { immediate: true }
)
watch(value, (content) => {
  try {
    if (content) localStorage.setItem(storageKey(), content)
    else localStorage.removeItem(storageKey())
  } catch {
    /* 浏览器禁用本地存储时不影响正常提问 */
  }
})

function submit() {
  const text = value.value.trim()
  if (text && !props.disabled) {
    try {
      localStorage.removeItem(storageKey())
    } catch {
      /* ignore */
    }
    // 通知页面发送这条消息
    emit('send', text)
    value.value = ''
  }
}
</script>
<template>
  <form @submit.prevent="submit">
    <textarea
      v-model="value"
      :disabled="disabled"
      maxlength="4000"
      placeholder="输入学习问题；Enter 发送，Shift+Enter 换行"
      @keydown.enter.exact.prevent="submit"
    ></textarea
    ><button v-if="streaming" class="stop" type="button" @click="$emit('stop')">停止生成</button
    ><button v-else :disabled="disabled || !value.trim()">发送</button>
  </form>
</template>
<style scoped>
form {
  display: flex;
  gap: 10px;
  padding: 12px;
  border-top: 1px solid #e8edf6;
  background: #fff;
}
textarea {
  flex: 1;
  min-height: 42px;
  max-height: 110px;
  padding: 9px;
  border: 1px solid #dce5f4;
  border-radius: 8px;
  resize: vertical;
  font: inherit;
}
button {
  align-self: end;
  padding: 9px 16px;
  border: 0;
  border-radius: 8px;
  background: #496fe4;
  color: #fff;
  cursor: pointer;
}
button.stop {
  background: #e25a62;
}
button:disabled {
  background: #b9c4dc;
}
</style>
