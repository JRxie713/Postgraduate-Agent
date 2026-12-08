import { request, TOKEN_KEY } from '../../api/http'
export const getPreference = () => request('/assistant/preference')
export const updatePreference = (body) => request('/assistant/preference', { method: 'PUT', body })
export const createSession = (body = {}) => request('/assistant/sessions', { method: 'POST', body })
export const renameSession = (id, title) =>
  request(`/assistant/sessions/${id}`, { method: 'PUT', body: { title } })
export const listSessions = () => request('/assistant/sessions')
export const deleteSession = (id) => request(`/assistant/sessions/${id}`, { method: 'DELETE' })
export const listMessages = (id) => request(`/assistant/sessions/${id}/messages`)
export const sendMessage = (id, content) =>
  request(`/assistant/sessions/${id}/messages`, { method: 'POST', body: { content } })
export const deleteMessage = (sessionId, messageId) =>
  request(`/assistant/sessions/${sessionId}/messages/${messageId}`, { method: 'DELETE' })
export const getEncouragement = () => request(`/assistant/encouragement?t=${Date.now()}`)

export async function streamMessage(id, content, { signal, onDelta } = {}) {
  const token = localStorage.getItem(TOKEN_KEY)
  // 发送问题，保持连接以接收流式回答
  const response = await fetch(`/api/assistant/sessions/${id}/messages/stream`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    body: JSON.stringify({ content }),
    signal
  })
  const contentType = response.headers.get('content-type') || ''
  if (!response.ok || !contentType.includes('text/event-stream')) {
    const result = await response.json().catch(() => null)
    throw new Error(result?.message || `请求失败（HTTP ${response.status}）`)
  }
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let completed = null
  while (true) {
    const { value, done } = await reader.read()
    buffer += decoder.decode(value || new Uint8Array(), { stream: !done }).replace(/\r\n/g, '\n')
    let boundary = buffer.indexOf('\n\n')
    while (boundary >= 0) {
      const block = buffer.slice(0, boundary)
      buffer = buffer.slice(boundary + 2)
      let event = 'message'
      const dataLines = []
      for (const line of block.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim()
        if (line.startsWith('data:')) dataLines.push(line.slice(5).trim())
      }
      if (dataLines.length) {
        const data = JSON.parse(dataLines.join('\n'))
        if (event === 'delta') onDelta?.(data.content || '') // 收到一小段 AI 回答
        if (event === 'done') {
          completed = data
          reader.cancel().catch(() => {})
          return completed
        }
        if (event === 'error') throw new Error(data.message || '回答生成失败')
      }
      boundary = buffer.indexOf('\n\n')
    }
    if (done) break
  }
  if (!completed) throw new Error('回答连接提前结束')
  return completed
}
