<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  option: { type: Object, required: true },
  label: { type: String, required: true }
})
const host = ref(null)
let chart, resizeObserver, intersectionObserver, frame, runtimePromise
let visible = false
let disposed = false
const runtimeLoaders = {
  bar: () => import('./echartsBarRuntime'),
  line: () => import('./echartsLineRuntime'),
  pie: () => import('./echartsPieRuntime')
}

async function ensureChart() {
  const type = props.option.series?.[0]?.type
  runtimePromise ||= runtimeLoaders[type]()
  const { init } = await runtimePromise
  if (disposed || chart || !host.value) return
  chart = init(host.value, null, { renderer: 'svg' })
  render()
}

function render() {
  if (!visible) return
  cancelAnimationFrame(frame)
  frame = requestAnimationFrame(() => {
    if (disposed || !visible || !host.value?.clientWidth || !host.value?.clientHeight || document.hidden) return
    if (!chart) {
      void ensureChart()
      return
    }
    chart.resize()
    // Reuse one instance; deterministic updates do not replay entry animations.
    chart.setOption(
      { ...props.option, animation: false, aria: { enabled: true } },
      { notMerge: true, lazyUpdate: true }
    )
  })
}
// 父组件通过 computed 整体替换配置，无需递归遍历大型图表对象。
watch(() => props.option, render)
onMounted(() => {
  resizeObserver = new ResizeObserver(render)
  resizeObserver.observe(host.value)
  intersectionObserver = new IntersectionObserver((entries) => {
    if (!entries.some((entry) => entry.isIntersecting)) return
    visible = true
    intersectionObserver?.disconnect()
    render()
  }, { rootMargin: '200px 0px' })
  intersectionObserver.observe(host.value)
  document.addEventListener('visibilitychange', render)
})
onBeforeUnmount(() => {
  disposed = true
  cancelAnimationFrame(frame)
  resizeObserver?.disconnect()
  intersectionObserver?.disconnect()
  document.removeEventListener('visibilitychange', render)
  chart?.dispose()
  chart = null
})
</script>

<template><div ref="host" class="echart" role="img" :aria-label="label"></div></template>
<style scoped>
.echart {
  display: block;
  width: 100%;
  height: 240px;
  min-width: 0;
  overflow: hidden;
}
</style>
