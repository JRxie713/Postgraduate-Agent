import { TOKEN_KEY } from './http.js'

// Streaming fetch supports Authorization headers, unlike the browser EventSource constructor.
export function subscribeDashboard({ url, onSnapshot, onStatus }) {
  let stopped = false
  let controller
  let reconnect
  let watchdog
  let attempt = 0
  let generation = 0

  function armWatchdog() {
    clearTimeout(watchdog)
    watchdog = setTimeout(() => controller?.abort(), 45000)
  }

  async function connect() {
    if (stopped || document.hidden) return
    const current = ++generation
    controller = new AbortController()
    onStatus('connecting')
    armWatchdog()
    try {
      const response = await fetch(url, {
        headers: {
          Authorization: `Bearer ${localStorage.getItem(TOKEN_KEY) || ''}`,
          Accept: 'text/event-stream'
        },
        signal: controller.signal,
        cache: 'no-store'
      })
      if (stopped || current !== generation) return
      if (response.status === 401 || response.status === 403) {
        stopped = true
        onStatus('expired')
        return
      }
      if (!response.ok || !response.headers.get('content-type')?.includes('text/event-stream')) {
        throw new Error('推送连接不可用')
      }
      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      while (!stopped && current === generation) {
        const { done, value } = await reader.read()
        if (stopped || current !== generation) return
        if (done) break
        armWatchdog()
        buffer += decoder.decode(value, { stream: true })
        buffer = buffer.replace(/\r\n/g, '\n')
        let boundary
        while ((boundary = buffer.indexOf('\n\n')) >= 0) {
          const frame = buffer.slice(0, boundary)
          buffer = buffer.slice(boundary + 2)
          const event = parseDashboardEvent(frame)
          if (event.type === 'expired') {
            stopped = true
            onStatus('expired')
            controller.abort()
            return
          }
          if (event.type === 'snapshot') {
            onSnapshot(JSON.parse(event.data))
            attempt = 0
            onStatus('connected')
          }
        }
      }
    } catch {
      // A new connection or unmount supersedes late chunks and errors from the old stream.
    } finally {
      if (current === generation) {
        clearTimeout(watchdog)
        controller?.abort()
        if (!stopped && !document.hidden) {
          onStatus('reconnecting')
          reconnect = setTimeout(connect, Math.min(30000, 1000 * 2 ** attempt++))
        }
      }
    }
  }

  function visibilityChanged() {
    generation++
    clearTimeout(reconnect)
    clearTimeout(watchdog)
    controller?.abort()
    if (stopped) return
    if (document.hidden) onStatus('paused')
    else connect()
  }

  document.addEventListener('visibilitychange', visibilityChanged)
  connect()
  return () => {
    stopped = true
    generation++
    clearTimeout(reconnect)
    clearTimeout(watchdog)
    controller?.abort()
    document.removeEventListener('visibilitychange', visibilityChanged)
  }
}

export function parseDashboardEvent(frame) {
  let type = 'message'
  const data = []
  for (const line of frame.split('\n')) {
    if (line.startsWith('event:')) type = line.slice(6).trim()
    if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
  }
  return { type, data: data.join('\n') }
}

export const streamStatusText = {
  connecting: '正在连接实时推送…',
  connected: '实时推送已连接',
  reconnecting: '实时推送断开，正在重连…',
  paused: '页面隐藏，推送已暂停',
  expired: '登录状态已失效，请重新登录',
  disabled: '实时推送已暂停'
}
