<script setup>
defineProps({ modelValue: String })
defineEmits(['update:modelValue'])
</script>
<template>
  <div class="modes">
    <button
      v-for="item in [
        { id: 'TOP_STUDENT', name: '学霸', tip: '清晰高效，重在方法' },
        { id: 'GENTLE', name: '温柔', tip: '耐心陪伴，慢慢拆解' },
        { id: 'STRICT', name: '严管', tip: '目标明确，督促执行' }
      ]"
      :key="item.id"
      :class="{ active: modelValue === item.id }"
      @click="$emit('update:modelValue', item.id)"
    >
      <b>{{ item.name }}</b><small>{{ item.tip }}</small>
    </button>
  </div>
</template>
<style scoped>
.modes {
  display: flex;
  gap: 8px;
}
.modes button {
  flex: 1;
  padding: 8px;
  border: 1px solid #dfe7f5;
  border-radius: 10px;
  background: #fff;
  color: #63718b;
  cursor: pointer;
}
.modes button.active {
  border-color: #638cff;
  background: #edf3ff;
  color: #3462d4;
}
.modes b,
.modes small {
  display: block;
}
.modes small {
  font-size: 10px;
  margin-top: 3px;
}
</style>
