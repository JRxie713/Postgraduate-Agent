<script setup>
import { computed, ref } from 'vue'

const props = defineProps({ sessions: Array, currentId: [String, Number] })
const emit = defineEmits(['select', 'create', 'remove', 'rename'])
const keyword = ref('')
const filteredSessions = computed(() => {
  const value = keyword.value.trim().toLowerCase()
  if (!value) return props.sessions || []
  return (props.sessions || []).filter((session) => session.title?.toLowerCase().includes(value))
})

function rename(session) {
  const title = window.prompt('修改会话名称', session.title)
  if (title?.trim() && title.trim() !== session.title) emit('rename', session.id, title.trim())
}
</script>

<template>
  <aside>
    <button class="new" @click="$emit('create')">＋ 新建会话</button>
    <input v-model="keyword" class="search" type="search" placeholder="搜索历史会话" />
    <p>历史会话</p>
    <div
      v-for="session in filteredSessions"
      :key="session.id"
      :class="['session', { active: session.id === currentId }]"
      @click="$emit('select', session.id)"
    >
      <span :title="session.title">{{ session.title }}</span>
      <div class="tools">
        <button title="重命名" @click.stop="rename(session)">✎</button>
        <button title="删除会话" @click.stop="$emit('remove', session.id)">×</button>
      </div>
    </div>
    <em v-if="!sessions?.length">还没有会话，开始提问吧。</em>
    <em v-else-if="!filteredSessions.length">没有匹配的会话。</em>
  </aside>
</template>

<style scoped>
aside {
  padding: 12px;
  border-right: 1px solid #e7edf6;
  background: #fbfcff;
}
.new {
  width: 100%;
  padding: 9px;
  border: 0;
  border-radius: 9px;
  background: #496fe4;
  color: #fff;
  cursor: pointer;
}
.search {
  box-sizing: border-box;
  width: 100%;
  margin-top: 10px;
  padding: 7px 9px;
  border: 1px solid #dce5f4;
  border-radius: 7px;
  background: #fff;
  font-size: 12px;
  outline: none;
}
.search:focus {
  border-color: #7899ed;
}
p {
  margin: 12px 0 6px;
  font-size: 12px;
  color: #8390a6;
}
.session {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 5px;
  padding: 9px;
  border-radius: 8px;
  cursor: pointer;
  color: #536079;
  font-size: 13px;
}
.session span {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.session.active {
  background: #eaf1ff;
  color: #2f61d3;
}
.tools {
  display: flex;
  flex-shrink: 0;
}
.session button {
  padding: 1px 3px;
  border: 0;
  background: none;
  color: inherit;
  cursor: pointer;
}
.session button:hover {
  color: #174ebf;
}
em {
  display: block;
  margin: 18px 6px;
  font-size: 12px;
  color: #9aa5b8;
  font-style: normal;
}
</style>
