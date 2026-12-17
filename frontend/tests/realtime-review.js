import { createApp, ref, nextTick, onBeforeUnmount, h } from 'vue'
import { getInstanceByDom } from 'echarts/core'
import LearningCenter from '../src/features/learning/LearningCenter.vue'
import RecommendPanel from '../src/features/school-analytics/panels/RecommendPanel.vue'
import '../src/style.css'

// Isolated visual fixture: no real credentials, database or Kafka are used.
localStorage.setItem('accessToken', 'visual-fixture-only')
let mode = 'live', behavior = 0
const controllers = new Set()
const summary = {
  todaySeconds: 3600, totalSeconds: 123000, goalMinutes: 60, achieved: true, streak: 4, updatedAt: new Date().toISOString(),
  practice: { answered: 20, correct: 16 }, tasks: { done: 5, todo: 3 }, interviews: { completed: 2, averageScore: 85 },
  mockScores: [{ id: 1, score: 300 }, { id: 2, score: 350 }], current: null,
  records: ['PRACTICE', 'INTERVIEW', 'MOCK'].map((source, i) => ({ id: `fixture-${i}`, source, subject: '数学',
    status: 'ENDED', started_ms: Date.now() - 3600000, total_seconds: 600 })),
  ranking: [], pendingEvents: 0,
  sources: [{ source: 'PRACTICE', seconds: 1800 }, { source: 'INTERVIEW', seconds: 1200 }, { source: 'MOCK', seconds: 600 }],
  subjects: [{ subject: '数学', seconds: 3200 }, { subject: '英语', seconds: 1800 }],
  calendar: [], trend: Array.from({ length: 7 }, (_, i) => ({ date: `2026-12-${11 + i}`, seconds: 1200 + i * 500, achieved: i > 4 }))
}
function result() {
  const item = (school, id) => ({ id, school, major: '计算机科学与技术', schoolLevel: '211', region: '北京', scoreLine: 345,
    ratio: 3, enrollNum: 30, scoreGap: 5, riskLevel: '稳', probabilityLow: .5, probabilityHigh: .7,
    heatScore: behavior * 5, behaviorScore: school === 'B校' ? behavior * 20 : 0,
    reasons: ['预估分高于往年复试线 5 分', behavior ? '结合近期行为兴趣排序' : '按分数匹配排序'], risks: ['关注招生政策变化'] })
  return { rush: [], steady: behavior ? [item('B校', 2), item('A校', 1)] : [item('A校', 1), item('B校', 2)], safe: [],
    notRecommended: [], strategyNote: '验收夹具：行为变化调整同档顺序，概率保持不变', generatedAt: new Date().toISOString(),
    profile: { activeLabel: '稳定关注', activeScore: 30, viewCount: behavior, searchCount: 1, favoriteCount: behavior,
      compareCount: 0, staySeconds: 10, topSchools: [] } }
}
const json = (data) => Response.json({ code: 200, data })
window.fetch = async (url, options = {}) => {
  if (String(url).includes('/recommend/stream')) {
    if (mode === 'offline') throw new TypeError('Fixture offline')
    const encoder = new TextEncoder()
    let timer, connection
    const body = new ReadableStream({
      start(controller) {
        connection = controller; controllers.add(controller)
        function send(event, data) { controller.enqueue(encoder.encode(`event:${event}\ndata:${JSON.stringify(data)}\n\n`)) }
        const update = () => send('recommendation', { result: result(), updatedAt: Date.now(), featureUpdatedAt: Date.now() })
        update()
        let last = behavior
        timer = setInterval(() => {
          if (mode === 'silent') return
          send('heartbeat', { at: Date.now(), featureUpdatedAt: Date.now() })
          if (last !== behavior) { last = behavior; update() }
        }, 1000)
        options.signal?.addEventListener('abort', () => { clearInterval(timer); controllers.delete(controller); try { controller.close() } catch { /* Already closed by the disconnect control. */ } }, { once: true })
      },
      cancel() { clearInterval(timer); controllers.delete(connection) }
    })
    return new Response(body, { headers: { 'Content-Type': 'text/event-stream' } })
  }
  if (String(url).includes('/learning/summary')) return json(summary)
  if (String(url).includes('/school/recommend')) return json(result())
  if (String(url).includes('/school/options')) return json([{ region: '北京' }])
  if (String(url).includes('/school/events')) {
    const event = JSON.parse(options.body)
    if (['VIEW', 'FAVORITE', 'COMPARE'].includes(event.eventType)) behavior++
    return json({ accepted: true })
  }
  return json({})
}
createApp({
  components: { LearningCenter, RecommendPanel },
  setup() {
    const show = ref(true), narrow = ref(false), info = ref('模拟接口验收；不代表真实服务链路'), disposed = ref(0)
    async function toggle() {
      const instances = [...document.querySelectorAll('.echart')].map(getInstanceByDom).filter(Boolean)
      show.value = !show.value
      await nextTick()
      disposed.value = instances.filter((i) => i.isDisposed()).length
    }
    const metrics = setInterval(() => {
      info.value = `存活图表：${[...document.querySelectorAll('.echart')].filter((el) => getInstanceByDom(el)).length}；推送连接：${controllers.size}；已释放：${disposed.value}`
    }, 500)
    onBeforeUnmount(() => clearInterval(metrics))
    function offline() { mode = 'offline'; for (const c of controllers) c.close(); controllers.clear() }
    return { show, narrow, info, toggle, offline, live: () => { mode = 'live' }, silent: () => { mode = 'silent' } }
  },
  render() {
    return h('div', { style: 'padding:16px;background:#f4f6fb;min-height:100vh' }, [
      h('header', { style: 'position:sticky;top:0;background:white;z-index:99;padding:10px;display:flex;gap:10px;flex-wrap:wrap' }, [
        h('strong', '模拟接口验收夹具'),
        h('button', { onClick: this.toggle }, '切换学习中心挂载'),
        h('button', { onClick: () => { this.narrow = !this.narrow } }, '切换窄屏'),
        h('button', { onClick: this.offline }, '模拟断流'),
        h('button', { onClick: this.silent }, '模拟静默卡死'),
        h('button', { onClick: this.live }, '恢复推送'), h('span', this.info)
      ]),
      h('main', { style: { maxWidth: this.narrow ? '390px' : '1920px', margin: 'auto' } }, [
        this.show ? h(LearningCenter) : null, h(RecommendPanel, { userId: 7 })
      ])
    ])
  }
}).mount('#app')
