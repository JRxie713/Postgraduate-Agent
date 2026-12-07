<script setup>
defineProps({
  show: { type: Boolean, default: false },
  answered: { type: Number, default: 0 },
  total: { type: Number, default: 0 },
  submitting: { type: Boolean, default: false }
})

defineEmits(['confirm', 'cancel'])
</script>

<template>
  <div v-if="show" class="mask">
    <div class="dialog">
      <h3>确认交卷？</h3>
      <p class="summary">
        已作答 {{ answered }} / {{ total }} 题
        <span v-if="total - answered > 0">，还有 {{ total - answered }} 题未作答</span>。
      </p>
      <p class="hint">交卷后将自动判分并生成成绩报告，交卷后不能继续修改答案。</p>
      <div class="actions">
        <button class="ghost" type="button" :disabled="submitting" @click="$emit('cancel')">继续作答</button>
        <button class="primary" type="button" :disabled="submitting" @click="$emit('confirm')">
          {{ submitting ? '交卷中…' : '确认交卷' }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mask {
  position: fixed;
  inset: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(16, 28, 48, 0.4);
}
.dialog {
  width: min(420px, calc(100vw - 40px));
  padding: 24px;
  border-radius: 14px;
  background: #ffffff;
  box-shadow: 0 18px 48px rgba(22, 35, 58, 0.22);
}
h3 {
  margin: 0 0 12px;
  font-size: 18px;
  color: var(--color-text);
}
.summary {
  margin: 0 0 8px;
  font-size: 14px;
  color: var(--color-text-body);
}
.hint {
  margin: 0 0 20px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--color-text-muted);
}
.actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
button {
  padding: 9px 18px;
  border-radius: 8px;
  font-size: 13px;
  cursor: pointer;
}
.ghost {
  border: 1px solid var(--color-line-strong);
  background: #ffffff;
  color: var(--color-text-body);
}
.primary {
  border: none;
  background: var(--color-primary);
  color: #ffffff;
}
button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}
</style>
