<script setup>
import { onMounted, onUnmounted, ref } from 'vue'

const visible = ref(false)

function updateVisible() {
  visible.value = window.scrollY > 300
}

function scrollToTop() {
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  window.scrollTo({ top: 0, behavior: reduceMotion ? 'auto' : 'smooth' })
}

onMounted(() => {
  updateVisible()
  window.addEventListener('scroll', updateVisible, { passive: true })
})

onUnmounted(() => {
  window.removeEventListener('scroll', updateVisible)
})
</script>

<template>
  <button
    v-if="visible"
    class="back-to-top"
    type="button"
    aria-label="回到顶部"
    title="回到顶部"
    @click="scrollToTop"
  >
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
      <path d="m5 12 7-7 7 7" />
      <path d="M12 19V5" />
    </svg>
    <span>回到顶部</span>
  </button>
</template>

<style scoped>
.back-to-top {
  position: fixed;
  right: 28px;
  bottom: 28px;
  z-index: 35;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-width: 44px;
  height: 44px;
  padding: 0 15px;
  border: 1px solid var(--color-line-strong);
  border-radius: var(--radius-pill);
  background: rgba(255, 255, 255, 0.96);
  color: var(--color-text-body);
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.14);
  backdrop-filter: blur(8px);
  font-size: 13px;
  cursor: pointer;
}
.back-to-top svg {
  width: 16px;
  height: 16px;
}
.back-to-top:hover {
  border-color: var(--color-primary);
  background: var(--color-primary);
  color: #ffffff;
  transform: translateY(-2px);
}
@media (max-width: 640px) {
  .back-to-top {
    right: 16px;
    bottom: 16px;
  }
}
</style>
