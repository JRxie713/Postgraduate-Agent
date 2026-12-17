<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { init, use } from 'echarts/core'
import { BarChart, PieChart, LineChart } from 'echarts/charts'
import {
  GridComponent,
  TooltipComponent,
  LegendComponent,
  AriaComponent,
  MarkLineComponent
} from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'

use([
  BarChart,
  PieChart,
  LineChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  AriaComponent,
  MarkLineComponent,
  SVGRenderer
])
const props = defineProps({
  option: { type: Object, required: true },
  label: { type: String, required: true }
})
const host = ref(null)
let chart, observer, frame
function render() {
  cancelAnimationFrame(frame)
  frame = requestAnimationFrame(() => {
    if (!host.value?.clientWidth || !host.value?.clientHeight || document.hidden) return
    chart ||= init(host.value, null, { renderer: 'svg' })
    chart.resize()
    // Reuse one instance; deterministic updates do not replay entry animations.
    chart.setOption(
      { ...props.option, animation: false, aria: { enabled: true } },
      { notMerge: true, lazyUpdate: true }
    )
  })
}
watch(() => props.option, render, { deep: true })
onMounted(() => {
  observer = new ResizeObserver(render)
  observer.observe(host.value)
  document.addEventListener('visibilitychange', render)
  window.addEventListener('resize', render)
  render()
})
onBeforeUnmount(() => {
  cancelAnimationFrame(frame)
  observer?.disconnect()
  document.removeEventListener('visibilitychange', render)
  window.removeEventListener('resize', render)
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
