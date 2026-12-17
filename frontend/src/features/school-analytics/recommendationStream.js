import { TOKEN_KEY } from '../../api/http.js'

// Buffers partial UTF-8-decoded frames, including CRLF and multi-line data.
export function createEventParser(onEvent) {
  let buffer = ''
  return (text) => {
    buffer += text
    if (buffer.length > 1024 * 1024) throw new Error('推送数据过大')
    let match
    while ((match = /\r?\n\r?\n/.exec(buffer))) {
      const frame = buffer.slice(0, match.index)
      buffer = buffer.slice(match.index + match[0].length)
      let event = 'message'
      const data = []
      for (const line of frame.split(/\r?\n/)) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
      }
      if (data.length) onEvent(event, JSON.parse(data.join('\n')))
    }
  }
}

/** Fetch SSE supports Bearer auth without placing credentials in the URL. */
export function startRecommendationStream(criteria, { onResult, onStatus, onHeartbeat }) {
  let stopped = false, controller, retry, watchdog, failures = 0
  let lastFrame = 0
  async function connect() {
    if (stopped) return
    controller = new AbortController()
    lastFrame = Date.now()
    onStatus('connecting', '正在连接实时推荐…')
    watchdog = setInterval(() => {
      if (Date.now() - lastFrame > 25000) controller.abort()
    }, 5000)
    try {
      const token = localStorage.getItem(TOKEN_KEY)
      const response = await fetch('/api/school/recommend/stream', {
        method: 'POST', signal: controller.signal,
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream', Authorization: `Bearer ${token || ''}` },
        body: JSON.stringify(criteria)
      })
      if (response.status === 401 || response.status === 403) {
        stopped = true
        onStatus('auth', '登录已失效，请重新登录')
        return
      }
      if (!response.ok || !response.headers.get('content-type')?.includes('text/event-stream') || !response.body) {
        throw new Error('实时推荐连接暂不可用')
      }
      const parse = createEventParser((event, payload) => {
        if (stopped) return
        lastFrame = Date.now()
        if (event === 'auth-expired') {
          stopped = true
          controller.abort()
          onStatus('auth', payload.message)
        } else if (event === 'recommendation') {
          failures = 0
          onResult(payload)
          onStatus('live', '实时推荐已连接')
        } else if (event === 'heartbeat') {
          failures = 0
          onHeartbeat(payload)
          onStatus('live', '实时推荐已连接')
        } else if (event === 'unavailable') {
          onStatus('stale', payload.message)
        }
      })
      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      try {
        while (!stopped) {
          const { value, done } = await reader.read()
          if (done) break
          parse(decoder.decode(value, { stream: true }))
        }
      } finally {
        await reader.cancel().catch(() => {})
        reader.releaseLock()
      }
      if (!stopped) throw new Error('推送已断开')
    } catch {
      if (!stopped) onStatus('stale', '连接中断，保留上次结果，正在自动重连…')
    } finally {
      clearInterval(watchdog)
      controller.abort()
      if (!stopped) {
        const delay = Math.min(30000, 1000 * 2 ** Math.min(failures++, 5))
        retry = setTimeout(connect, delay + Math.random() * 300)
      }
    }
  }
  connect()
  return () => {
    stopped = true
    clearTimeout(retry)
    clearInterval(watchdog)
    controller?.abort()
  }
}
