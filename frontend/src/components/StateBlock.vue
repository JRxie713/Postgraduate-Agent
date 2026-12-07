<script setup>
/**
 * 通用三态占位块（对齐《Web 应用界面设计》原则五 / 坑 3）
 * 覆盖「加载中 / 空数据 / 加载失败」三条非晴天路径，全局复用，
 * 避免各页面自己写一句「暂无数据」导致样式和措辞不一致。
 */
defineProps({
  type: {
    type: String,
    default: 'empty',
    validator: (v) => ['loading', 'empty', 'error'].includes(v)
  },
  title: { type: String, default: '' },
  text: { type: String, default: '' }
})
</script>

<template>
  <div class="state-block" :class="`state-block--${type}`" role="status" aria-live="polite">
    <span class="state-icon" aria-hidden="true">
      <svg v-if="type === 'loading'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
        <path d="M12 3a9 9 0 1 0 9 9" />
      </svg>
      <svg v-else-if="type === 'error'" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
        <circle cx="12" cy="12" r="9" />
        <path d="M12 7.5v5.5M12 16.4h.01" />
      </svg>
      <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
        <path d="M4 8.5 12 4l8 4.5v7L12 20l-8-4.5v-7Z" />
        <path d="M4 8.5 12 13l8-4.5M12 13v7" />
      </svg>
    </span>
    <p class="state-title">
      {{ title || (type === 'loading' ? '正在加载…' : type === 'error' ? '加载失败' : '暂无数据') }}
    </p>
    <p v-if="text" class="state-text">{{ text }}</p>
    <div v-if="$slots.default" class="state-action">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.state-block {
  display: grid;
  justify-items: center;
  gap: var(--space-2);
  padding: var(--space-6) var(--space-4);
  border: 1px dashed var(--color-line-strong);
  border-radius: var(--radius-md);
  background: var(--color-surface);
  text-align: center;
}
.state-icon {
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  border-radius: var(--radius-pill);
  background: var(--color-primary-soft);
  color: var(--color-primary);
}
.state-icon svg {
  width: 24px;
  height: 24px;
}
.state-block--loading .state-icon svg {
  animation: state-spin 0.9s linear infinite;
}
.state-block--error {
  border-color: rgba(217, 45, 63, 0.35);
  background: rgba(217, 45, 63, 0.04);
}
.state-block--error .state-icon {
  background: rgba(217, 45, 63, 0.12);
  color: var(--color-danger);
}
.state-title {
  margin: 0;
  font-size: var(--text-base);
  font-weight: 600;
  color: var(--color-text);
}
.state-text {
  margin: 0;
  max-width: 42ch;
  font-size: var(--text-sm);
  color: var(--color-text-muted);
}
.state-action {
  margin-top: var(--space-1);
}
@keyframes state-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
