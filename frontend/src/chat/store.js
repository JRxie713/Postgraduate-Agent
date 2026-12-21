import { reactive } from 'vue'
import { Client } from '@stomp/stompjs'
import * as api from '../api/chat'

// 分片上传：2MB 一片、3 片并发；后端 multipart 单请求上限 20MB，留足余量
const CHUNK_SIZE = 2 * 1024 * 1024
const UPLOAD_CONCURRENCY = 3
const MAX_CHUNK_ATTEMPTS = 4

// 断线重连：指数退避 + 抖动，避免服务端重启时所有客户端同一时刻集中重连
const RECONNECT_BASE_DELAY = 1000
const RECONNECT_MAX_DELAY = 30000

// 假连接检测：应用层心跳（服务端 /app/chat.ping 回 pong），防止 socket 表面存活但实际不可达
const HEARTBEAT_INTERVAL = 20000
const HEARTBEAT_TIMEOUT = 45000

// 离线消息补拉：分页循环追平，单页失败做指数退避重试
const RESYNC_MAX_ROUNDS = 50
const RESYNC_PAGE_SIZE = 100
const RESYNC_RETRIES = 2
const RESYNC_RETRY_BASE_DELAY = 500

/**
 * 聊天全局状态（不引入 Pinia，沿用项目现有的 reactive 单例方式）
 *
 * 服务端以数据库为准：消息落库后经 Redis 广播到所有实例；
 * 客户端按消息 id 去重排序，断线重连后用 afterId 补拉。
 */
export const chat = reactive({
  userId: null,
  connected: false,
  connecting: false,
  error: '',
  sessions: [],
  currentSessionId: null,
  messages: {},
  messagesVersion: {},   // 会话消息重新加载的版本号，驱动列表定位到最新一条
  hasMore: {},
  loadingMessages: false,
  loadingMore: false,
  members: {},
  contacts: [],
  typing: {},
  readCursor: {},
  groupRead: {},
  totalUnread: 0,
  uploading: false,
  uploadPercent: 0,
  uploadStage: ''   // checking / uploading / merging / instant
})

let client = null
let reconnectTimer = null
let reconnectAttempt = 0
let manualClose = false
let userQueueSubscribed = false
let heartbeatTimer = null
let lastPongAt = 0
const sessionSubs = new Map()
const fileUrlCache = new Map()
const typingTimers = {}
const lastReadSent = {}
let lastTypingAt = 0
let visibilityBound = false

export function connect(userId) {
  if (!userId) return
  chat.userId = userId
  manualClose = false
  bindVisibility()
  if (client || chat.connecting || reconnectTimer) return
  openClient()
}

/**
 * 票据是一次性的，因此重连必须重新申请票据；这里关闭 stompjs 自带的自动重连，
 * 改为每次重连都创建新连接。
 */
async function openClient() {
  if (!chat.userId || manualClose) return
  chat.connecting = true
  const res = await api.getWsTicket()//申请票据
  if (!res || res.code !== 200) {
    chat.connecting = false
    chat.error = res && res.message ? res.message : '获取聊天连接票据失败'
    scheduleReconnect()
    return
  }

  const protocol = location.protocol === 'https:' ? 'wss' : 'ws'
  const brokerURL = `${protocol}://${location.host}${res.data.wsPath || '/ws'}?ticket=${encodeURIComponent(res.data.ticket)}`

  const current = new Client({
    brokerURL,
    reconnectDelay: 0,
    heartbeatIncoming: 10000,
    heartbeatOutgoing: 10000,
    debug: () => {}
  })
  client = current

  current.onConnect = () => {
    chat.connected = true
    chat.connecting = false
    chat.error = ''
    reconnectAttempt = 0
    startHeartbeat()
    userQueueSubscribed = false
    sessionSubs.clear()
    subscribeUserQueues()
    // 重连成功后先刷新会话（补齐离线期间的未读数），再补拉当前会话消息
    loadSessions()
    if (chat.currentSessionId) resyncSession(chat.currentSessionId)
  }

  current.onWebSocketClose = () => {
    chat.connected = false
    chat.connecting = false
    userQueueSubscribed = false
    sessionSubs.clear()
    stopHeartbeat()
    if (client === current) client = null
    scheduleReconnect()
  }

  current.onStompError = (frame) => {
    chat.error = (frame && frame.headers && frame.headers.message) || '聊天连接异常'
    chat.connected = false
    chat.connecting = false
    stopHeartbeat()
    if (client === current) client = null
    try {
      current.deactivate()
    } catch (e) {
      // 忽略关闭异常
    }
    scheduleReconnect()
  }

  current.onDisconnect = () => {
    chat.connected = false
    stopHeartbeat()
  }

  try {
    current.activate()
  } catch (e) {
    chat.connecting = false
    if (client === current) client = null
    scheduleReconnect()
  }
}

/**
 * 指数退避 + 抖动：第 n 次重连等待 min(30s, 1s * 2^n)，并在 [delay/2, delay] 内随机，
 * 既避免服务端故障时全网客户端同时重连，也避免固定 4 秒导致的长尾等待。
 */
function nextReconnectDelay() {
  const ceiling = Math.min(RECONNECT_MAX_DELAY, RECONNECT_BASE_DELAY * Math.pow(2, reconnectAttempt))
  const half = ceiling / 2
  return Math.round(half + Math.random() * half)
}

function scheduleReconnect() {
  if (manualClose || !chat.userId || reconnectTimer) return
  const delay = nextReconnectDelay()
  reconnectAttempt += 1
  reconnectTimer = setTimeout(() => {
    reconnectTimer = null
    openClient()
  }, delay)
}

/** 应用层心跳：服务端 /app/chat.ping 会回 pong，超时未收到即判定为假连接 */
function startHeartbeat() {
  stopHeartbeat()
  lastPongAt = Date.now()
  heartbeatTimer = setInterval(() => {
    if (!client || !chat.connected) return
    if (Date.now() - lastPongAt > HEARTBEAT_TIMEOUT) {
      console.warn('[chat] 心跳超时，判定为假连接，主动断开并重连')
      forceReconnect()
      return
    }
    try {
      client.publish({
        destination: '/app/chat.ping',
        headers: { 'content-type': 'text/plain;charset=UTF-8' },
        body: ''
      })
    } catch {
      // 发布失败交给下一次心跳超时处理
    }
  }, HEARTBEAT_INTERVAL)
}

function stopHeartbeat() {
  if (heartbeatTimer) {
    clearInterval(heartbeatTimer)
    heartbeatTimer = null
  }
}

/** 假连接无法靠 close 事件感知，这里主动销毁并走退避重连 */
function forceReconnect() {
  stopHeartbeat()
  const current = client
  client = null
  chat.connected = false
  chat.connecting = false
  userQueueSubscribed = false
  sessionSubs.clear()
  if (current) {
    try {
      current.deactivate()
    } catch {
      // 忽略关闭异常
    }
  }
  scheduleReconnect()
}

export function disconnect() {
  manualClose = true
  reconnectAttempt = 0
  stopHeartbeat()
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  const current = client
  client = null
  if (current) {
    try {
      current.deactivate()
    } catch (e) {
      // 忽略关闭异常
    }
  }
  chat.connected = false
  chat.connecting = false
  chat.userId = null
  chat.currentSessionId = null
  chat.sessions = []
  chat.messages = {}
  chat.hasMore = {}
  chat.members = {}
  chat.typing = {}
  chat.readCursor = {}
  chat.groupRead = {}
  chat.totalUnread = 0
  sessionSubs.clear()
  userQueueSubscribed = false
}

export async function loadSessions() {
  const res = await api.listSessions()
  if (res.code !== 200) {
    chat.error = res.message || '加载会话失败'
    return
  }
  chat.sessions = res.data || []
  sortSessions()
  recomputeUnread()
  chat.sessions.forEach((session) => ensureSessionSubscription(session.id))
}

export async function openSession(sessionId) {
  if (!sessionId) return
  chat.currentSessionId = sessionId
  const session = chat.sessions.find((item) => item.id === sessionId)
  if (session) session.unreadCount = 0
  recomputeUnread()
  ensureSessionSubscription(sessionId)

  await loadMembers(sessionId)

  chat.loadingMessages = true
  const res = await api.listMessages(sessionId, { size: 30 })
  chat.loadingMessages = false
  if (res.code === 200) {
    chat.messages[sessionId] = res.data || []
    chat.hasMore[sessionId] = (res.data || []).length >= 30
    // 在消息赋值之后再递增版本，确保监听方拿到的已是新列表
    chat.messagesVersion[sessionId] = (chat.messagesVersion[sessionId] || 0) + 1
    if (chat.currentSessionId === sessionId) markCurrentRead(true)
  } else {
    chat.error = res.message || '加载消息失败'
  }
}

export async function loadMore() {
  const sessionId = chat.currentSessionId
  const list = chat.messages[sessionId]
  if (!sessionId || !list || !list.length || chat.loadingMore) return
  chat.loadingMore = true
  const res = await api.listMessages(sessionId, { beforeId: list[0].id, size: 30 })
  chat.loadingMore = false
  if (res.code === 200 && res.data && res.data.length) {
    chat.messages[sessionId] = mergeMessages(res.data, list)
    chat.hasMore[sessionId] = res.data.length >= 30
  } else {
    chat.hasMore[sessionId] = false
  }
}

export async function loadMembers(sessionId) {
  const res = await api.listMembers(sessionId)
  if (res.code === 200) {
    chat.members[sessionId] = res.data || []
  }
}

export async function loadContacts() {
  const res = await api.listContacts()
  if (res.code === 200) {
    chat.contacts = res.data || []
  }
}

export function sendText(text) {
  const sessionId = chat.currentSessionId
  const content = text == null ? '' : text.trim()
  if (!sessionId || !content) return false
  if (!client || !chat.connected) {
    chat.error = '聊天连接已断开，正在重连'
    return false
  }
  client.publish({
    destination: '/app/chat.send',
    headers: { 'content-type': 'text/plain;charset=UTF-8' },
    body: JSON.stringify({
      sessionId,
      clientMsgId: uuid(),
      msgType: 'TEXT',
      content
    })
  })
  return true
}

/**
 * 发送附件：整文件秒传 + Redis 断点续传 + 坏片重传
 *
 * 流程与服务端约定一致：
 *   1. check  问服务端已收到哪些分片（同一个文件刷新页面后 fileId 不变，所以能续传）
 *   2. upload 只传缺的分片，3 片并发；某片返回 409（服务端判定损坏）就从 0 重传该片
 *   3. merge  合并落库拿到 fileId，再用 WebSocket 发出 IMAGE / FILE 消息
 */
export async function sendFile(file, { simulateBadChunk = false, simulateOutOfOrder = false } = {}) {
  const sessionId = chat.currentSessionId
  if (!sessionId || !file) return false
  if (!client || !chat.connected) {
    chat.error = '聊天连接已断开，正在重连'
    return false
  }
  if (chat.uploading) {
    chat.error = '已有文件正在上传，请等待完成'
    return false
  }
  if (!file.size) {
    chat.error = '不能发送空文件'
    return false
  }
  const isImage = file.type && file.type.startsWith('image/')
  const limit = isImage ? 10 * 1024 * 1024 : 100 * 1024 * 1024
  if (file.size > limit) {
    chat.error = isImage ? '图片不能超过 10MB' : '文件不能超过 100MB'
    return false
  }

  chat.uploading = true
  chat.uploadPercent = 0
  chat.uploadStage = 'checking'
  try {
    const fileSha256 = await sha256Hex(await file.arrayBuffer())
    const fileId = await buildFileId(file, fileSha256)
    const totalChunks = Math.max(1, Math.ceil(file.size / CHUNK_SIZE))

    // 1. 先查整文件哈希；未秒传时，同一个响应还会带回 Redis 中已收到的分片。
    const check = await api.checkChatChunks({
      sessionId,
      fileId,
      fileName: file.name,
      totalChunks,
      fileSha256,
      fileSize: file.size,
      contentType: file.type || ''
    })
    if (check.code !== 200) {
      throw new Error(check.message || '检查文件失败')
    }

    let attachment = null
    if (check.data && check.data.instant) {
      if (!check.data.file) {
        throw new Error('秒传响应缺少附件信息')
      }
      attachment = check.data.file
      chat.uploadStage = 'instant'
      chat.uploadPercent = 100
    } else {
      const chunks = Array.from({ length: totalChunks }, (_, i) => {
        const start = i * CHUNK_SIZE
        return {
          index: i + 1,
          start,
          size: Math.min(CHUNK_SIZE, file.size - start),
          done: false,
          progress: 0
        }
      })
      const uploaded = new Set((check.data && check.data.uploadedChunks) || [])
      chunks.forEach((c) => {
        if (uploaded.has(c.index)) {
          c.done = true
          c.progress = c.size
        }
      })
      refreshUploadPercent(chunks)

      // 2. 只补传缺的分片；存在已上传分片时明确展示断点续传状态。
      chat.uploadStage = uploaded.size > 0 ? 'resuming' : 'uploading'
      const demoChunkIndex = import.meta.env.DEV && simulateBadChunk ? Math.min(2, totalChunks) : 0
      const demoOutOfOrder = import.meta.env.DEV && simulateOutOfOrder && uploaded.size === 0 && totalChunks >= 3
      await uploadChunks(sessionId, fileId, file, chunks.filter((c) => !c.done), chunks,
        demoChunkIndex, demoOutOfOrder)

      // 3. 合并（合并时发现坏片会删掉，这里自动补传后重试）。
      if (demoOutOfOrder) {
        chat.uploadStage = 'reordering'
        await new Promise((resolve) => setTimeout(resolve, 1200))
      }
      chat.uploadStage = 'merging'
      const merged = await mergeWithRepair(sessionId, fileId, file, totalChunks, chunks, fileSha256)
      if (merged.code !== 200 || !merged.data) {
        throw new Error(merged.message || '合并分片失败')
      }
      attachment = merged.data
    }

    client.publish({
      destination: '/app/chat.send',
      headers: { 'content-type': 'text/plain;charset=UTF-8' },
      body: JSON.stringify({
        sessionId,
        clientMsgId: uuid(),
        msgType: isImage ? 'IMAGE' : 'FILE',
        fileId: attachment.id
      })
    })
    chat.uploadPercent = 100
    return true
  } catch (e) {
    chat.error = e.message || '文件上传失败'
    return false
  } finally {
    chat.uploading = false
    chat.uploadStage = ''
    chat.uploadPercent = 0
  }
}

// ============================== 分片上传实现 ==============================

/** 优先以内容哈希作为断点标识；不支持 Web Crypto 时退回文件元数据标识。 */
async function buildFileId(file, fileSha256) {
  if (fileSha256) return fileSha256
  const seed = new TextEncoder().encode(`${file.name}|${file.size}|${file.lastModified}`)
  const hex = await sha256Hex(seed)
  return hex ? hex.slice(0, 40) : `f${file.size.toString(36)}${file.lastModified.toString(36)}`
}

/** 浏览器支持 Web Crypto 时算 SHA-256；不支持（非安全上下文）返回 null，后端会跳过校验 */
async function sha256Hex(data) {
  if (typeof crypto !== 'undefined' && crypto.subtle) {
    const digest = await crypto.subtle.digest('SHA-256', data)
    return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('')
  }
  return null
}

/** 按「已完成片 + 进行中片」的字节数算整体百分比 */
function refreshUploadPercent(chunks) {
  let total = 0
  let loaded = 0
  chunks.forEach((c) => {
    total += c.size
    loaded += c.done ? c.size : Math.min(c.progress || 0, c.size)
  })
  chat.uploadPercent = total ? Math.round((loaded / total) * 100) : 0
}

/** 3 个 worker 从队列里取分片并发上传 */
async function uploadChunks(sessionId, fileId, file, pending, chunks, demoChunkIndex = 0, demoOutOfOrder = false) {
  const queue = [...pending]
  if (demoOutOfOrder) {
    const orderedDemo = [2, 3, 1].map((index) => queue.find((item) => item.index === index))
    if (orderedDemo.every(Boolean)) {
      chat.uploadStage = 'out-of-order'
      // 仅开发环境演示：逐片确保后端按 2、3、1 收到，合并仍由服务端按序号执行。
      for (const item of orderedDemo) {
        await uploadOneChunk(sessionId, fileId, file, item, chunks, demoChunkIndex)
        queue.splice(queue.indexOf(item), 1)
      }
    }
  }
  const workers = []
  const count = Math.min(UPLOAD_CONCURRENCY, queue.length)
  for (let i = 0; i < count; i += 1) {
    workers.push(
      (async () => {
        while (queue.length) {
          await uploadOneChunk(sessionId, fileId, file, queue.shift(), chunks, demoChunkIndex)
        }
      })()
    )
  }
  await Promise.all(workers)
}

async function uploadOneChunk(sessionId, fileId, file, chunk, chunks, demoChunkIndex) {
  const blob = file.slice(chunk.start, chunk.start + chunk.size)
  const chunkSha256 = await sha256Hex(await blob.arrayBuffer())
  const simulateBadChunk = chunk.index === demoChunkIndex
  chunk.progress = 0
  refreshUploadPercent(chunks)

  for (let attempt = 0; attempt < MAX_CHUNK_ATTEMPTS; attempt += 1) {
    let requestBlob = blob
    if (simulateBadChunk && attempt === 0) {
      if (!chunkSha256) throw new Error('坏片演示需要浏览器支持 Web Crypto')
      // 仅开发环境演示：篡改实际字节但保留原哈希，让后端识别坏片；重试仍发送原始分片。
      const bytes = new Uint8Array(await blob.arrayBuffer())
      bytes[0] = (bytes[0] + 1) % 256
      requestBlob = new Blob([bytes], { type: blob.type })
      chat.uploadStage = 'corrupting'
    }
    const result = await api.uploadChatChunk({
      sessionId,
      fileId,
      chunkIndex: chunk.index,
      chunk: requestBlob,
      chunkSha256,
      onProgress: (loaded) => {
        chunk.progress = Math.min(loaded, chunk.size)
        refreshUploadPercent(chunks)
      }
    })
    if (result.ok) {
      chunk.done = true
      chunk.progress = chunk.size
      refreshUploadPercent(chunks)
      if (simulateBadChunk && attempt > 0) {
        chat.uploadStage = 'retry-success'
        await new Promise((resolve) => setTimeout(resolve, 1200))
      }
      return
    }
    // 409 = 服务端发现坏片并已删除，从 0 重传这一片；其他错误直接失败
    chunk.progress = 0
    if (result.code !== 409) {
      throw new Error(`第 ${chunk.index} 片上传失败：${result.message}`)
    }
    if (simulateBadChunk && attempt === 0) {
      chat.uploadStage = 'retrying'
      await new Promise((resolve) => setTimeout(resolve, 1200))
    }
  }
  throw new Error(`第 ${chunk.index} 片连续 ${MAX_CHUNK_ATTEMPTS} 次校验失败，请重试`)
}

/** 合并；若合并阶段发现坏片（服务端已删除），重新 check 后只补传缺的片 */
async function mergeWithRepair(sessionId, fileId, file, totalChunks, chunks, fileSha256) {
  let failure = ''
  for (let round = 0; round < 3; round += 1) {
    const result = await api.mergeChatChunks({
      sessionId,
      fileId,
      fileName: file.name,
      totalChunks,
      contentType: file.type || '',
      fileSha256
    })
    if (result.code === 200) {
      return result
    }
    failure = result.message || '合并分片失败'

    const check = await api.checkChatChunks({
      sessionId,
      fileId,
      fileName: file.name,
      totalChunks,
      fileSha256,
      fileSize: file.size,
      contentType: file.type || ''
    })
    if (check.code !== 200) {
      throw new Error(failure)
    }
    // 补传期间另一个请求可能已完成相同内容，直接采用秒传结果。
    if (check.data && check.data.instant && check.data.file) {
      return { code: 200, data: check.data.file }
    }
    const uploaded = new Set((check.data && check.data.uploadedChunks) || [])
    const missing = chunks.filter((c) => !uploaded.has(c.index))
    if (!missing.length) {
      throw new Error(failure)
    }
    missing.forEach((c) => {
      c.done = false
      c.progress = 0
    })
    refreshUploadPercent(chunks)
    chat.uploadStage = 'uploading'
    await uploadChunks(sessionId, fileId, file, missing, chunks)
    chat.uploadStage = 'merging'
  }
  throw new Error(failure || '多次合并仍失败，请重试')
}

export async function recall(messageId) {
  const res = await api.recallMessage(messageId)
  if (res.code !== 200) {
    chat.error = res.message || '撤回失败'
    return false
  }
  applyRecall(res.data)
  return true
}

export function sendTyping() {
  const sessionId = chat.currentSessionId
  if (!sessionId || !client || !chat.connected) return
  const now = Date.now()
  if (now - lastTypingAt < 2500) return
  lastTypingAt = now
  client.publish({
    destination: '/app/chat.typing',
    headers: { 'content-type': 'text/plain;charset=UTF-8' },
    body: JSON.stringify({ sessionId })
  })
}

export async function startPrivateSession(peerId) {
  const res = await api.createPrivateSession(peerId)
  if (res.code !== 200 || !res.data) {
    chat.error = res.message || '创建会话失败'
    return false
  }
  await loadSessions()
  await openSession(res.data.id)
  return true
}

export async function createGroupSession(name, memberIds) {
  const res = await api.createGroupSession({ name, memberIds })
  if (res.code !== 200 || !res.data) {
    chat.error = res.message || '创建群聊失败'
    return false
  }
  await loadSessions()
  await openSession(res.data.id)
  return true
}

export async function addGroupMembers(sessionId, memberIds) {
  const res = await api.addMembers(sessionId, memberIds)
  if (res.code !== 200) {
    chat.error = res.message || '添加成员失败'
    return false
  }
  await loadMembers(sessionId)
  await loadSessions()
  return true
}

export async function getFileUrl(fileId) {
  if (!fileId) return ''
  // 下载地址有效期 10 分钟，本地缓存 8 分钟后重新换取
  const cached = fileUrlCache.get(fileId)
  if (cached && Date.now() - cached.at < 8 * 60 * 1000) return cached.promise
  const promise = api.getFileUrl(fileId).then((res) => {
    if (res.code === 200 && res.data) return res.data.url
    fileUrlCache.delete(fileId)
    return ''
  })
  fileUrlCache.set(fileId, { promise, at: Date.now() })
  return promise
}

export function readLabel(message) {
  if (!message || message.senderId !== chat.userId) return ''
  const session = chat.sessions.find((item) => item.id === message.sessionId)
  if (session && session.type === 'GROUP') {
    const map = chat.groupRead[message.sessionId] || {}
    let count = 0
    Object.keys(map).forEach((key) => {
      if (Number(key) >= Number(message.id)) count = Math.max(count, map[key])
    })
    return count > 1 ? `已读 ${count}/${session.memberCount || ''}` : '已送达'
  }
  return (chat.readCursor[message.sessionId] || 0) >= message.id ? '已读' : '已送达'
}

export function typingName(sessionId) {
  const item = chat.typing[sessionId]
  return item && item.name ? item.name : ''
}

export function previewOf(message) {
  if (!message) return ''
  if (message.status === 'RECALLED') return '[消息已撤回]'
  if (message.msgType === 'IMAGE') return '[图片]'
  if (message.msgType === 'FILE') return `[文件] ${message.fileName || ''}`
  const text = message.content || ''
  return text.length > 40 ? `${text.slice(0, 40)}…` : text
}

export function markCurrentRead(force = false) {
  const sessionId = chat.currentSessionId
  const list = chat.messages[sessionId]
  if (!sessionId || !list || !list.length) return
  // 只上报服务端真实消息 id，本地临时消息（负数 / 字符串 id）不参与已读游标
  const lastId = lastServerMessageId(list)
  if (!lastId) return
  if (!force && (lastReadSent[sessionId] || 0) >= lastId) return
  lastReadSent[sessionId] = lastId
  const session = chat.sessions.find((item) => item.id === sessionId)
  if (session) session.unreadCount = 0
  recomputeUnread()
  api.markRead(sessionId, lastId).then((res) => {
    if (res.code !== 200) delete lastReadSent[sessionId]
  })
}

// ============================== 内部实现 ==============================

function subscribeUserQueues() {
  if (!client || userQueueSubscribed) return
  userQueueSubscribed = true
  client.subscribe('/user/queue/inbox', (frame) => handleInbox(parse(frame.body)))
  client.subscribe('/user/queue/ack', (frame) => handleAck(parse(frame.body)))
}

function ensureSessionSubscription(sessionId) {
  if (!client || !client.connected || sessionSubs.has(sessionId)) return
  const sub = client.subscribe(`/topic/session/${sessionId}`, (frame) => {
    handleSessionEvent(parse(frame.body))
  })
  sessionSubs.set(sessionId, sub)
}

function handleSessionEvent(event) {
  if (!event) return
  if (event.event === 'MESSAGE') {
    onMessage(event.message)
  } else if (event.event === 'READ') {
    onRead(event.read)
  } else if (event.event === 'RECALL') {
    applyRecall(event.recall)
  } else if (event.event === 'TYPING') {
    onTyping(event.typing)
  }
}

function handleInbox(event) {
  if (!event) return
  if (event.event === 'SESSION_CREATED' && event.session) {
    const session = event.session
    if (!chat.sessions.some((item) => item.id === session.id)) {
      chat.sessions.unshift(session)
      sortSessions()
      recomputeUnread()
      ensureSessionSubscription(session.id)
    }
  }
}

function handleAck(ack) {
  if (!ack) return
  // 任何服务端回执（含心跳 pong）都说明连接真实可用，刷新假连接检测时间
  lastPongAt = Date.now()
  if (!ack.ok) {
    chat.error = ack.message || '消息发送失败'
  }
}

function onMessage(message) {
  if (!message) return
  const session = chat.sessions.find((item) => item.id === message.sessionId)
  if (!session) {
    loadSessions()
    return
  }
  appendMessage(message.sessionId, message)
  session.lastMsgId = message.id
  session.lastMsgPreview = previewOf(message)
  session.lastMsgTime = message.createTime
  sortSessions()
  delete chat.typing[message.sessionId]

  if (message.senderId !== chat.userId) {
    if (message.sessionId === chat.currentSessionId && !document.hidden) {
      markCurrentRead()
    } else {
      session.unreadCount = (session.unreadCount || 0) + 1
      recomputeUnread()
    }
  }
}

function onRead(read) {
  if (!read || read.userId === chat.userId) return
  const session = chat.sessions.find((item) => item.id === read.sessionId)
  if (session && session.type === 'GROUP') {
    const map = chat.groupRead[read.sessionId] || {}
    map[read.lastReadMsgId] = read.readCount || 0
    chat.groupRead[read.sessionId] = map
  } else {
    const current = chat.readCursor[read.sessionId] || 0
    chat.readCursor[read.sessionId] = Math.max(current, read.lastReadMsgId || 0)
  }
}

function onTyping(typing) {
  if (!typing || typing.userId === chat.userId) return
  chat.typing[typing.sessionId] = { name: typing.name, at: Date.now() }
  if (typingTimers[typing.sessionId]) clearTimeout(typingTimers[typing.sessionId])
  typingTimers[typing.sessionId] = setTimeout(() => {
    delete chat.typing[typing.sessionId]
  }, 3000)
}

function applyRecall(recall) {
  if (!recall) return
  const list = chat.messages[recall.sessionId]
  if (!list) return
  const index = list.findIndex((item) => item.id === recall.messageId)
  if (index >= 0) {
    const target = list[index]
    list[index] = {
      ...target,
      status: 'RECALLED',
      content: null,
      fileId: null,
      fileName: null,
      fileSize: null,
      contentType: null
    }
    const session = chat.sessions.find((item) => item.id === recall.sessionId)
    if (session && session.lastMsgId === recall.messageId) {
      session.lastMsgPreview = '[消息已撤回]'
    }
  }
}

function appendMessage(sessionId, message) {
  const list = chat.messages[sessionId] || []
  const index = list.findIndex((item) => item.id === message.id)
  if (index >= 0) list[index] = message
  else list.push(message)
  list.sort((a, b) => a.id - b.id)
  chat.messages[sessionId] = list
}

function mergeMessages(older, current) {
  const map = new Map()
  older.concat(current).forEach((item) => map.set(item.id, item))
  return Array.from(map.values()).sort((a, b) => a.id - b.id)
}

/**
 * 单次请求失败重试：最多重试 2 次，退避 500ms、1000ms（500ms * 2^attempt）。
 * 仍失败则抛出，由补拉循环记录日志并停止，避免把未追平误判成已读。
 */
async function fetchWithRetry(fn, retries = RESYNC_RETRIES, baseDelay = RESYNC_RETRY_BASE_DELAY) {
  let lastError = null
  for (let attempt = 0; attempt <= retries; attempt += 1) {
    try {
      const result = await fn()
      if (result && result.code === 200) return result
      lastError = new Error((result && result.message) || '请求失败')
    } catch (e) {
      lastError = e
    }
    if (attempt < retries) {
      await sleep(baseDelay * Math.pow(2, attempt))
    }
  }
  throw lastError || new Error('请求失败')
}

/**
 * 从列表末尾向前找最后一个服务端有效 id（正数），跳过负数 / 字符串 id 的本地临时消息。
 */
function lastServerMessageId(list) {
  if (!Array.isArray(list)) return undefined
  for (let i = list.length - 1; i >= 0; i -= 1) {
    const id = list[i] && list[i].id
    if (typeof id === 'number' && id > 0) return id
  }
  return undefined
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/**
 * 断线恢复后的离线消息补拉：按 afterId 游标循环追平。
 *
 * 只有真正追平（返回条数小于 pageSize 或返回空）才标记已读；
 * 轮数达到上限或请求重试后仍失败时保留未读，等待下一次重连继续补拉。
 */
async function resyncSession(sessionId) {
  let caughtUp = false
  try {
    for (let round = 0; round < RESYNC_MAX_ROUNDS; round += 1) {
      const list = chat.messages[sessionId] || []
      const afterId = lastServerMessageId(list)
      const res = await fetchWithRetry(() =>
        api.listMessages(sessionId, { afterId, size: RESYNC_PAGE_SIZE }))
      const page = res.data || []
      if (!page.length) {
        caughtUp = true
        break
      }
      page.forEach((item) => appendMessage(sessionId, item))
      if (page.length < RESYNC_PAGE_SIZE) {
        caughtUp = true
        break
      }
    }
  } catch (e) {
    console.error('[chat] 离线消息补拉失败，保留未读状态，等待下次重连', e)
    return false
  }
  if (!caughtUp) {
    console.warn(`[chat] 离线消息补拉达到上限 ${RESYNC_MAX_ROUNDS} 轮仍未追平，暂不标记已读`)
    return false
  }
  if (chat.currentSessionId === sessionId) markCurrentRead(true)
  return true
}

function sortSessions() {
  chat.sessions.sort((a, b) =>
    String(b.lastMsgTime || '').localeCompare(String(a.lastMsgTime || '')))
}

function recomputeUnread() {
  chat.totalUnread = chat.sessions.reduce((sum, session) => {
    if (session.id === chat.currentSessionId) return sum
    return sum + (session.unreadCount || 0)
  }, 0)
}

function parse(body) {
  try {
    return JSON.parse(body)
  } catch (e) {
    return null
  }
}

function uuid() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID().replace(/-/g, '')
  }
  return `${Date.now()}${Math.random().toString(16).slice(2, 10)}`
}

function bindVisibility() {
  if (visibilityBound) return
  visibilityBound = true
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) handleResume()
  })
  window.addEventListener('online', handleResume)
}

/**
 * 回到前台 / 网络恢复：假连接或系统静默断网后，立即重连并补拉离线期间别人发的消息。
 */
function handleResume() {
  if (!chat.userId || manualClose) return
  if (!chat.connected) {
    if (chat.connecting) return
    if (reconnectTimer) {
      clearTimeout(reconnectTimer)
      reconnectTimer = null
    }
    reconnectAttempt = 0
    openClient()
    return
  }
  // 连接仍在：刷新会话未读，并按 afterId 补拉当前会话，补齐可能漏收的消息
  loadSessions()
  if (chat.currentSessionId) resyncSession(chat.currentSessionId)
  else markCurrentRead()
}
