import { request, TOKEN_KEY } from './http'

export const getWsTicket = () => request('/chat/ws-ticket', { method: 'POST' })

export const listSessions = () => request('/chat/sessions')

export const listContacts = () => request('/chat/contacts')

export const createPrivateSession = (peerId) =>
  request('/chat/sessions/private', { method: 'POST', body: { peerId } })

export const createGroupSession = (payload) =>
  request('/chat/sessions/group', { method: 'POST', body: payload })

export const getSession = (id) => request(`/chat/sessions/${id}`)

export const listMembers = (id) => request(`/chat/sessions/${id}/members`)

export const addMembers = (id, memberIds) =>
  request(`/chat/sessions/${id}/members`, { method: 'POST', body: { memberIds } })

export const listMessages = (id, { afterId, beforeId, size = 30 } = {}) => {
  const params = new URLSearchParams({ size: String(size) })
  if (afterId) params.set('afterId', String(afterId))
  if (beforeId) params.set('beforeId', String(beforeId))
  return request(`/chat/sessions/${id}/messages?${params.toString()}`)
}

export const markRead = (id, lastReadMsgId) =>
  request(`/chat/sessions/${id}/read`, { method: 'POST', body: { lastReadMsgId } })

export const recallMessage = (id) => request(`/chat/messages/${id}/recall`, { method: 'POST' })

export const getFileUrl = (id) => request(`/chat/files/${id}/url`)

/**
 * 上传前检查：先按整文件哈希尝试秒传，未命中时返回已收分片（断点续传依据）
 */
export const checkChatChunks = ({
  sessionId,
  fileId,
  fileName,
  totalChunks,
  fileSha256,
  fileSize,
  contentType
}) =>
  request('/chat/files/chunk/check', {
    method: 'POST',
    body: { sessionId, fileId, fileName, totalChunks, fileSha256, fileSize, contentType }
  })

/**
 * 分片上传第二步：传单个分片
 *
 * 用 XHR 而不是 fetch，是因为只有 XHR 的 upload.onprogress 能拿到上传进度。
 * 返回 { ok, code, message }；code === 409 表示服务端判定该片损坏（已删除），需要重传。
 */
export function uploadChatChunk({ sessionId, fileId, chunkIndex, chunk, chunkSha256, onProgress }) {
  return new Promise((resolve) => {
    const form = new FormData()
    form.append('sessionId', String(sessionId))
    form.append('fileId', fileId)
    form.append('chunkIndex', String(chunkIndex))
    if (chunkSha256) {
      form.append('chunkSha256', chunkSha256)
    }
    form.append('file', chunk, `${fileId}-${chunkIndex}.part`)

    const xhr = new XMLHttpRequest()
    xhr.open('POST', '/api/chat/files/chunk/upload')
    const token = localStorage.getItem(TOKEN_KEY)
    if (token) {
      xhr.setRequestHeader('Authorization', `Bearer ${token}`)
    }
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && onProgress) {
        onProgress(e.loaded, e.total)
      }
    }
    xhr.onload = () => {
      let body = null
      try {
        body = JSON.parse(xhr.responseText)
      } catch (e) {
        // 非 JSON 响应（例如网关错误页），下面统一按 HTTP 状态处理
      }
      resolve({
        ok: xhr.status === 200 && !!body && body.code === 200,
        code: body && body.code != null ? body.code : xhr.status,
        message: (body && body.message) || `HTTP ${xhr.status}`
      })
    }
    xhr.onerror = () => resolve({ ok: false, code: 0, message: '网络异常，分片上传失败' })
    xhr.send(form)
  })
}

/**
 * 分片上传第三步：合并分片，返回附件元数据（含 fileId，用于随后发消息）
 */
export async function mergeChatChunks({
  sessionId,
  fileId,
  fileName,
  totalChunks,
  contentType,
  fileSha256
}) {
  const token = localStorage.getItem(TOKEN_KEY)
  const form = new FormData()
  form.append('sessionId', String(sessionId))
  form.append('fileId', fileId)
  form.append('fileName', fileName)
  form.append('totalChunks', String(totalChunks))
  if (contentType) {
    form.append('contentType', contentType)
  }
  if (fileSha256) {
    form.append('fileSha256', fileSha256)
  }

  let res
  try {
    res = await fetch('/api/chat/files/chunk/merge', {
      method: 'POST',
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      body: form
    })
  } catch (e) {
    return { code: 0, message: '无法连接后端服务，请确认 8080 端口已启动' }
  }
  try {
    return await res.json()
  } catch (e) {
    return { code: res.status, message: `合并分片失败（HTTP ${res.status}）` }
  }
}
