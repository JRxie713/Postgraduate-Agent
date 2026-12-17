import test from 'node:test'
import assert from 'node:assert/strict'
import { parseDashboardEvent, subscribeDashboard } from '../src/api/dashboardStream.js'

test('SSE parser separates snapshots, multiline data and heartbeat comments', () => {
  assert.deepEqual(parseDashboardEvent('event: snapshot\ndata: {"count":\ndata: 3}'), {
    type: 'snapshot',
    data: '{"count":\n3}'
  })
  assert.deepEqual(parseDashboardEvent(': heartbeat'), { type: 'message', data: '' })
})

function environment(t, fetch) {
  const document = new EventTarget()
  document.hidden = false
  t.mock.method(globalThis, 'fetch', fetch)
  for (const [key, value] of Object.entries({
    document,
    localStorage: { getItem: () => 'test-token' }
  })) {
    const original = Object.getOwnPropertyDescriptor(globalThis, key)
    Object.defineProperty(globalThis, key, { configurable: true, value })
    t.after(() => {
      if (original) Object.defineProperty(globalThis, key, original)
      else delete globalThis[key]
    })
  }
}

test('authenticated streaming handles split CRLF and Chinese text without polling', async t => {
  let sentHeaders
  let calls = 0
  const encoder = new TextEncoder()
  environment(t, async (url, options) => {
    calls++
    sentHeaders = options.headers
    const stream = new ReadableStream({
      start(controller) {
        options.signal.addEventListener('abort', () => controller.error(new Error('aborted')))
        const bytes = encoder.encode('event: snapshot\r\ndata: {"name":"学生","count":2}\r\n\r\n')
        for (let i = 0; i < bytes.length; i++) controller.enqueue(bytes.slice(i, i + 1))
      }
    })
    return new Response(stream, { headers: { 'content-type': 'text/event-stream' } })
  })
  let stop
  const snapshot = await new Promise(resolve => {
    stop = subscribeDashboard({ url: '/api/realtime/learning', onSnapshot: resolve, onStatus() {} })
  })
  stop()
  assert.deepEqual(snapshot, { name: '学生', count: 2 })
  assert.equal(sentHeaders.Authorization, 'Bearer test-token')
  assert.equal(calls, 1)
})

test('authorization failure stops reconnecting and reports expired status', async t => {
  environment(t, async () => new Response('', { status: 401 }))
  let stop
  const status = await new Promise(resolve => {
    stop = subscribeDashboard({
      url: '/api/realtime/admin',
      onSnapshot() {
        assert.fail('Unauthorized snapshot')
      },
      onStatus(value) {
        if (value === 'expired') resolve(value)
      }
    })
  })
  stop()
  assert.equal(status, 'expired')
})

test('disconnected transport reconnects and receives a full current snapshot', async t => {
  t.mock.timers.enable({ apis: ['setTimeout'] })
  let calls = 0
  environment(t, async (url, options) => {
    calls++
    const stream = new ReadableStream({
      start(controller) {
        if (calls === 1) {
          controller.close()
        } else {
          options.signal.addEventListener('abort', () => controller.error(new Error('aborted')))
          controller.enqueue(new TextEncoder().encode('event: snapshot\ndata: {"version":2}\n\n'))
        }
      }
    })
    return new Response(stream, { headers: { 'content-type': 'text/event-stream' } })
  })
  let resolveReconnect
  const reconnecting = new Promise(resolve => { resolveReconnect = resolve })
  let resolveSnapshot
  const received = new Promise(resolve => { resolveSnapshot = resolve })
  const stop = subscribeDashboard({
    url: '/api/realtime/admin',
    onSnapshot: resolveSnapshot,
    onStatus(status) { if (status === 'reconnecting') resolveReconnect() }
  })
  await reconnecting
  t.mock.timers.tick(1000)
  assert.deepEqual(await received, { version: 2 })
  stop()
  assert.equal(calls, 2)
})

test('unmount aborts the transport and ignores late snapshots', async t => {
  let enqueue
  let signal
  environment(t, async (url, options) => {
    signal = options.signal
    return new Response(new ReadableStream({
      start(controller) { enqueue = data => controller.enqueue(new TextEncoder().encode(data)) }
    }), { headers: { 'content-type': 'text/event-stream' } })
  })
  let updates = 0
  const stop = subscribeDashboard({ url: '/api/realtime/admin', onSnapshot() { updates++ }, onStatus() {} })
  await new Promise(setImmediate)
  stop()
  enqueue('event: snapshot\ndata: {"version":99}\n\n')
  await new Promise(setImmediate)
  assert.equal(signal.aborted, true)
  assert.equal(updates, 0)
})
