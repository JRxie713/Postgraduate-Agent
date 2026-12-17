<script setup>
import { onMounted, ref, watch } from 'vue'
import { request } from '../api/http'

const props = defineProps({ revision: Object })
const emit = defineEmits(['count'])
const kind = ref('OPERATION')
const rows = ref([])
const total = ref(0)
const page = ref(1)
const busy = ref(false)
const error = ref('')
const selected = ref(null)
const actor = ref('')
const module = ref('')
const outcome = ref('')
const trace = ref('')
const from = ref('')
const to = ref('')
let pending = false
async function load() {
  if (busy.value) {
    pending = true
    return
  }
  busy.value = true
  try {
    const query = new URLSearchParams({
      kind: kind.value,
      actor: actor.value,
      module: module.value,
      outcome: outcome.value,
      trace: trace.value,
      page: String(page.value)
    })
    if (from.value) query.set('from', `${from.value}:00`)
    if (to.value) query.set('to', `${to.value}:59`)
    const response = await request(`/admin/logs?${query}`)
    if (response.code !== 200) throw new Error(response.message || '日志加载失败')
    rows.value = response.data.records
    total.value = response.data.total
    emit('count', response.data.todayErrors)
    error.value = ''
  } catch (cause) {
    error.value = cause.message
  } finally {
    busy.value = false
    if (pending) {
      pending = false
      load()
    }
  }
}
function search() {
  page.value = 1
  load()
}
function showErrors() {
  kind.value = 'ERROR'
  search()
}
function toggleKind() {
  kind.value = kind.value === 'ERROR' ? 'OPERATION' : 'ERROR'
  search()
}
function changePage(step) {
  page.value += step
  load()
}
defineExpose({ showErrors })
watch(() => props.revision, load)
onMounted(load)
</script>

<template>
  <section class="logs">
    <header>
      <h3>{{ kind === 'ERROR' ? '异常日志' : '操作日志' }}</h3>
      <button
        @click="toggleKind"
      >
        {{ kind === 'ERROR' ? '查看操作日志' : '查看异常日志' }}
      </button>
    </header>
    <form class="filters" @submit.prevent="search">
      <input v-model="actor" aria-label="操作人账号ID" placeholder="操作人账号 ID / system" />
      <input v-model="module" aria-label="模块" placeholder="模块，如 user、rbac、policy、Kafka" />
      <select v-model="outcome" aria-label="操作结果">
        <option value="">全部结果</option>
        <option value="SUCCESS">成功</option>
        <option value="FAILURE">失败</option>
      </select>
      <input v-model="trace" aria-label="追踪编号" placeholder="追踪编号" />
      <input v-model="from" type="datetime-local" aria-label="开始时间" />
      <input v-model="to" type="datetime-local" aria-label="结束时间" />
      <button :disabled="busy">查询</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>时间</th>
            <th>操作人</th>
            <th>模块</th>
            <th>操作</th>
            <th>结果</th>
            <th>耗时</th>
            <th>详情</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id">
            <td>{{ String(row.created_at).replace('T', ' ').slice(0, 19) }}</td>
            <td>{{ row.actor }}</td>
            <td>{{ row.module }}</td>
            <td>{{ row.action }}</td>
            <td :class="row.outcome">{{ row.outcome === 'SUCCESS' ? '成功' : '失败' }}</td>
            <td>{{ row.duration_ms }} ms</td>
            <td><button @click="selected = row">查看</button></td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-if="!rows.length && !busy">暂无日志，新操作发生后自动记录</p>
    <footer>
      <span>共 {{ total }} 条 · 第 {{ page }} 页</span
      ><button
        :disabled="page === 1 || busy"
        @click="changePage(-1)"
      >
        上一页</button
      ><button
        :disabled="page * 15 >= total || busy"
        @click="changePage(1)"
      >
        下一页
      </button>
    </footer>
    <dialog :open="!!selected" aria-label="日志详情">
      <template v-if="selected"
        ><header>
          <h3>日志详情</h3>
          <button @click="selected = null">关闭</button>
        </header>
        <p>追踪编号：{{ selected.trace_id }}</p>
        <p>{{ selected.action }}</p>
        <pre>{{ selected.detail || '该操作未采集请求参数或敏感内容。' }}</pre>
      </template>
    </dialog>
  </section>
</template>

<style scoped>
.logs {
  grid-column: 1 / -1;
  min-width: 0;
  background: white;
  border: 1px solid #e9eaf2;
  border-radius: 10px;
  padding: 16px;
}
header,
footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
h3 {
  font-size: 15px;
  margin: 0 0 10px;
}
.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
input,
select,
button {
  border: 1px solid #e0e2ec;
  border-radius: 6px;
  padding: 7px;
  font: inherit;
  font-size: 12px;
  background: white;
}
input {
  min-width: 0;
  width: 175px;
}
button {
  cursor: pointer;
  color: #6554df;
}
button:disabled {
  opacity: 0.5;
  cursor: default;
}
.table-wrap {
  overflow: auto;
}
table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  text-align: left;
}
td,
th {
  padding: 9px;
  border-bottom: 1px solid #f0f1f6;
  overflow-wrap: anywhere;
}
.SUCCESS {
  color: #25896d;
}
.FAILURE {
  color: #c45555;
}
p,
footer {
  font-size: 12px;
  color: #727b8c;
}
dialog[open] {
  position: fixed;
  inset: 10% 5% auto;
  max-width: 850px;
  max-height: 75vh;
  overflow: auto;
  z-index: 100;
  border: 1px solid #ddd;
  border-radius: 12px;
  box-shadow: 0 8px 80px #0004;
  padding: 24px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font-size: 12px;
}
</style>
