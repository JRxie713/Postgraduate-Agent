<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  disabled: { type: Boolean, default: false },
  uploading: { type: Boolean, default: false },
  progress: { type: Number, default: 0 },
  stage: { type: String, default: '' }
})
const emit = defineEmits(['send-text', 'send-file', 'typing'])

const text = ref('')
const imageInput = ref(null)
const fileInput = ref(null)

const uploadText = computed(() => {
  const label = {
    checking: '校验分片',
    uploading: '上传中',
    merging: '合并分片'
  }[props.stage] || '正在上传'
  return `${label} ${props.progress}%`
})

function submit() {
  const value = text.value.trim()
  if (!value || props.disabled) return
  // 不在此处清空：由父组件依据发送结果决定。发送失败（如断线）时保留输入，避免内容丢失。
  emit('send-text', value)
}

function clearText() {
  text.value = ''
}

defineExpose({ clearText })

function onEnter(event) {
  if (event.isComposing) return
  event.preventDefault()
  submit()
}

function pickImage(event) {
  const file = event.target.files && event.target.files[0]
  if (file) emit('send-file', file)
  event.target.value = ''
}

function pickFile(event) {
  const file = event.target.files && event.target.files[0]
  if (file) emit('send-file', file)
  event.target.value = ''
}
</script>

<template>
  <div class="composer">
    <div class="tools">
      <button type="button" class="tool" title="发送图片" :disabled="uploading" @click="imageInput.click()">图片</button>
      <button type="button" class="tool" title="发送文件" :disabled="uploading" @click="fileInput.click()">文件</button>
      <span v-if="uploading" class="uploading">
        <i class="upload-bar"><b :style="{ width: progress + '%' }"></b></i>
        {{ uploadText }}
      </span>
    </div>
    <textarea
      v-model="text"
      class="input"
      rows="2"
      placeholder="输入消息，Enter 发送，Shift + Enter 换行"
      :disabled="disabled"
      @input="emit('typing')"
      @keydown.enter.exact="onEnter"
    ></textarea>
    <button class="send" type="button" :disabled="disabled || !text.trim()" @click="submit">发送</button>
    <input ref="imageInput" type="file" accept="image/*" hidden @change="pickImage" />
    <input ref="fileInput" type="file" hidden @change="pickFile" />
  </div>
</template>

<style scoped>
.composer {
  display: grid;
  grid-template-columns: 1fr auto;
  grid-template-rows: auto auto;
  gap: 6px 10px;
  padding: 10px 14px 12px;
  border-top: 1px solid #edf1f7;
  background: #fff;
}
.tools {
  grid-column: 1 / 2;
  display: flex;
  align-items: center;
  gap: 8px;
}
.tool {
  border: 1px solid #e4eaf4;
  border-radius: 8px;
  background: #f8faff;
  padding: 3px 9px;
  color: #5c6a80;
  font-size: 11.5px;
  cursor: pointer;
}
.tool:hover {
  border-color: #c9d8f2;
  color: var(--color-primary);
}
.tool:disabled {
  border-color: #eef2f8;
  background: #fbfcff;
  color: #c4ccda;
  cursor: not-allowed;
}
.uploading {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11.5px;
  color: var(--color-primary);
}
.upload-bar {
  display: inline-block;
  width: 72px;
  height: 4px;
  border-radius: 999px;
  background: #e6eefc;
  overflow: hidden;
}
.upload-bar b {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, var(--color-primary), #6aa1fb);
  transition: width 0.2s ease;
}
.input {
  grid-column: 1 / 2;
  width: 100%;
  box-sizing: border-box;
  resize: none;
  border: 1px solid #e4eaf4;
  border-radius: 10px;
  padding: 8px 10px;
  font-size: 13px;
  line-height: 1.5;
  color: #1f2937;
  background: #fafcff;
  outline: none;
  font-family: inherit;
}
.input:focus {
  border-color: #9fc0f7;
  background: #fff;
}
.send {
  grid-column: 2 / 3;
  grid-row: 1 / 3;
  align-self: end;
  min-width: 74px;
  height: 60px;
  border: 0;
  border-radius: 10px;
  background: linear-gradient(135deg, var(--color-primary), #4a8cf5);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}
.send:disabled {
  background: #cfd9e8;
  cursor: not-allowed;
}
</style>
