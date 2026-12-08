<script setup>
defineProps({ card: Object, loading: Boolean, updated: Boolean })
defineEmits(['refresh'])
</script>
<template>
  <div class="card">
    <span>✦ {{ card?.title || '今日鼓励' }}</span>
    <p>{{ card?.content || '点击获取一句学习鼓励。' }}</p>
    <button :disabled="loading" @click="$emit('refresh')">
      {{ loading ? '获取中…' : updated ? '已更新，再来一句' : '获取鼓励' }}
    </button>
  </div>
</template>
<style scoped>
.card {
  padding: 13px;
  border-radius: 12px;
  background: #f0f5ff;
  color: #3c568f;
}
.card span {
  font-weight: 700;
}
.card p {
  margin: 7px 0;
  font-size: 13px;
  line-height: 1.5;
}
.card button {
  padding: 5px 9px;
  border: 1px solid #a9c1f7;
  border-radius: 7px;
  background: #fff;
  color: #476ccb;
  cursor: pointer;
}
</style>
