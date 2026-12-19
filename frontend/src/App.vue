<script setup>
import { defineAsyncComponent, onMounted, ref } from 'vue'
import LoginView from './views/LoginView.vue'
import { currentUser } from './api/auth'
import { REFRESH_KEY, TOKEN_KEY } from './api/http'

// 未登录首屏不下载工作台及其业务模块。
const HomeView = defineAsyncComponent(() => import('./views/HomeView.vue'))
const logged = ref(Boolean(localStorage.getItem(TOKEN_KEY)))
function onLogin() { logged.value = true }
function onLogout() { localStorage.removeItem(TOKEN_KEY); localStorage.removeItem(REFRESH_KEY); logged.value = false }
onMounted(async () => { if (!logged.value) return; const result = await currentUser(); if (result.code !== 200) onLogout() })
</script>

<template>
  <LoginView v-if="!logged" @success="onLogin" />
  <Suspense v-else>
    <HomeView @logout="onLogout" />
    <template #fallback><div class="boot-loading">页面加载中…</div></template>
  </Suspense>
</template>

<style>
.boot-loading {
  min-height: 100vh;
  display: grid;
  place-items: center;
  color: var(--color-text-muted);
  background: var(--color-bg);
}
</style>
