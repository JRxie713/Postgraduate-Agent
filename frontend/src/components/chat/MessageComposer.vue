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
const devDemo = import.meta.env.DEV
const simulateBadChunk = ref(false)
const simulateOutOfOrder = ref(false)

const uploadText = computed(() => {
  const label = {
    checking: '计算哈希并检查秒传',
    uploading: '上传中',
    resuming: '断点续传',
    corrupting: '已模拟分片损坏，等待后端校验',
    retrying: '坏片校验失败，正在重传',
    'retry-success': '坏片重传成功',
    'out-of-order': '乱序上传：2 → 3 → 1',
    reordering: '后端按序号重组：1 → 2 → 3',
    merging: '合并分片',
    instant: '秒传成功'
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
  if (file) {
    emit('send-file', file, {
      simulateBadChunk: simulateBadChunk.value,
      simulateOutOfOrder: simulateOutOfOrder.value
    })
  }
  event.target.value = ''
}
</script>

<template>
  <div class="composer">
    <div class="tools">
      <button type="button" class="tool" title="发送图片" :disabled="uploading" @click="imageInput.click()">图片</button>
      <button type="button" class="tool" title="发送文件" :disabled="uploading" @click="fileInput.click()">文件</button>
      <label v-if="devDemo" class="demo-toggle" title="仅开发环境：故意损坏一个分片，展示后端校验与前端重传">
        <input v-model="simulateBadChunk" type="checkbox" :disabled="uploading" @change="simulateOutOfOrder = false" />
        模拟坏片重传
      </label>
      <label v-if="devDemo" class="demo-toggle" title="仅开发环境：按2、3、1上传，验证后端按分片序号合并">
        <input v-model="simulateOutOfOrder" type="checkbox" :disabled="uploading" @change="simulateBadChunk = false" />
        模拟乱序重组
      </label>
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
  flex-wrap: wrap;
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
.demo-toggle {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: #8a94a6;
  font-size: 11px;
  white-space: nowrap;
  cursor: pointer;
}
.demo-toggle input {
  margin: 0;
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
