const colors = ['#4968e8', '#15a88b', '#e7a142', '#9a7ae8', '#4ca6d9']
const minutes = (seconds) => Math.round(Number(seconds || 0) / 6) / 10
export function learningCharts(data, days) {
  const axis = { axisLine: { show: false }, axisTick: { show: false }, axisLabel: { color: '#65718b' } }
  const tooltip = { trigger: 'axis', confine: true, renderMode: 'richText' }
  return {
    progress: {
      series: [{ id: 'goal', type: 'pie', radius: ['76%', '94%'], silent: true, label: { show: false },
        data: [{ name: '已完成', value: Math.min(data.todaySeconds, data.goalMinutes * 60), itemStyle: { color: colors[0] } },
          { name: '剩余', value: Math.max(0, data.goalMinutes * 60 - data.todaySeconds), itemStyle: { color: '#e9edfc' } }] }]
    },
    sources: {
      tooltip: { trigger: 'item', confine: true, renderMode: 'richText', valueFormatter: (v) => `${v} 分钟` },
      legend: { bottom: 0, type: 'scroll' }, color: colors,
      series: [{ id: 'sources', type: 'pie', radius: ['40%', '65%'], center: ['50%', '43%'],
        label: { show: false }, data: ['PRACTICE', 'INTERVIEW', 'MOCK'].map((source, i) => ({
          name: ['刷题', '复试', '模考'][i], value: minutes(data.sources.find((x) => x.source === source)?.seconds)
        })) }]
    },
    subjects: {
      tooltip: { ...tooltip, valueFormatter: (v) => `${v} 分钟` },
      grid: { left: 6, right: 45, top: 10, bottom: 20, containLabel: true },
      xAxis: { ...axis, type: 'value', name: '分钟' },
      yAxis: { ...axis, type: 'category', inverse: true, data: data.subjects.map((s) => s.subject),
        axisLabel: { width: 80, overflow: 'truncate' } },
      series: [{ id: 'subjects', type: 'bar', barMaxWidth: 22,
        data: data.subjects.map((s, i) => ({ name: s.subject, value: minutes(s.seconds), itemStyle: { color: colors[i % colors.length] } })) }]
    },
    trend: {
      tooltip: { ...tooltip, valueFormatter: (v) => `${v} 分钟` },
      grid: { left: 8, right: 10, top: 25, bottom: 10, containLabel: true },
      xAxis: { ...axis, type: 'category', data: data.trend.map((p) => p.date.slice(5)), axisLabel: { interval: days === 7 ? 0 : 'auto' } },
      yAxis: { ...axis, type: 'value', name: '分钟' },
      series: [{ id: 'trend', type: 'bar', barMaxWidth: 30,
        markLine: { silent: true, symbol: 'none', label: { formatter: '目标', position: 'insideEndTop' }, data: [{ yAxis: data.goalMinutes }] },
        data: data.trend.map((p) => ({ name: p.date, value: minutes(p.seconds), itemStyle: { color: p.achieved ? colors[1] : colors[0] } })) }]
    },
    scores: {
      tooltip, grid: { left: 5, right: 10, top: 10, bottom: 5, containLabel: true },
      xAxis: { ...axis, type: 'category', data: [...data.mockScores].reverse().map((e) => `#${e.id}`) },
      yAxis: { ...axis, type: 'value', min: 0 },
      series: [{ id: 'scores', type: 'line', connectNulls: false, data: [...data.mockScores].reverse().map((e) => e.score), itemStyle: { color: colors[0] } }]
    }
  }
}
