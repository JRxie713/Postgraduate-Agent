import test from 'node:test'
import assert from 'node:assert/strict'
import { createEventParser, startRecommendationStream } from '../src/features/school-analytics/recommendationStream.js'
import { learningCharts } from '../src/features/learning/chartOptions.js'

test('SSE handles fragmented CRLF and multiline JSON without duplicate delivery', () => {
  const events = []
  const parse = createEventParser((event, data) => events.push({ event, data }))
  parse('event:recommendation\r\ndata: {"text":\r')
  parse('\ndata: "中文"}\r\n\r')
  parse('\nevent:heartbeat\ndata:{"at":123}\n\n')
  assert.deepEqual(events, [{ event: 'recommendation', data: { text: '中文' } }, { event: 'heartbeat', data: { at: 123 } }])
})

test('SSE bounds unterminated frames', () => {
  assert.throws(() => createEventParser(() => {})('a'.repeat(1024 * 1024 + 1)))
})

test('stream uses auth headers, delivers updates and aborts on disposal', async () => {
  const originalFetch = globalThis.fetch
  const originalStorage = globalThis.localStorage
  let signal
  let deliver
  const received = new Promise((resolve) => { deliver = resolve })
  globalThis.localStorage = { getItem: () => 'test-token' }
  globalThis.fetch = async (url, options) => {
    assert.equal(url, '/api/school/recommend/stream')
    assert.equal(options.headers.Authorization, 'Bearer test-token')
    assert.equal(JSON.parse(options.body).major, '计算机')
    signal = options.signal
    return new Response(new ReadableStream({ start(controller) {
      controller.enqueue(new TextEncoder().encode('event:recommendation\ndata:{"result":{"safe":[]}}\n\n'))
    } }), { headers: { 'Content-Type': 'text/event-stream' } })
  }
  let stop
  try {
    stop = startRecommendationStream({ major: '计算机' }, {
      onResult: deliver, onStatus: () => {}, onHeartbeat: () => {}
    })
    assert.deepEqual(await received, { result: { safe: [] } })
    stop()
    assert.equal(signal.aborted, true)
  } finally {
    stop?.(); globalThis.fetch = originalFetch; globalThis.localStorage = originalStorage
  }
})

test('chart options retain zero data, goal line, source values and null exam scores', () => {
  const options = learningCharts({ todaySeconds: 0, goalMinutes: 60, sources: [], subjects: [],
    trend: [{ date: '2026-12-17', seconds: 120, achieved: true }], mockScores: [{ id: 1, score: null }] }, 7)
  assert.deepEqual(options.progress.series[0].data.map((d) => d.value), [0, 3600])
  assert.deepEqual(options.sources.series[0].data.map((d) => d.value), [0, 0, 0])
  assert.equal(options.trend.series[0].data[0].value, 2)
  assert.equal(options.trend.series[0].markLine.data[0].yAxis, 60)
  assert.deepEqual(options.scores.series[0].data, [null])
})
