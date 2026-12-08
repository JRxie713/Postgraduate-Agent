<script setup>
defineProps({ mode: { type: String, default: 'TOP_STUDENT' } })
const names = { TOP_STUDENT: '知行', GENTLE: '暖暖', STRICT: '教练' }
</script>
<template>
  <div class="avatar" :class="mode">
    <div class="face">◕‿◕</div>
    <strong>{{ names[mode] }}</strong><span>AI 导学助教</span>
  </div>
</template>
<style scoped>
.avatar {
  width: 132px;
  text-align: center;
  color: #30405d;
}
.face {
  display: grid;
  place-items: center;
  width: 88px;
  height: 88px;
  margin: auto;
  border-radius: 50%;
  background: linear-gradient(135deg, #8db7ff, #536dfe);
  color: #fff;
  font-size: 29px;
  box-shadow: 0 10px 25px #8db7ff77;
}
.avatar.GENTLE .face {
  background: linear-gradient(135deg, #f7a8c4, #d77caa);
}
.avatar.STRICT .face {
  background: linear-gradient(135deg, #f3a54a, #e56732);
}
strong,
span {
  display: block;
  margin-top: 7px;
}
span {
  margin-top: 2px;
  font-size: 12px;
  color: #77829a;
}
</style>
