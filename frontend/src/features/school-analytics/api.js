import { request } from '../../api/http'

/**
 * 第 5 组「择校、政策与实时热度」接口封装
 *
 * 统一走项目现有的 request()，自动带 Bearer 令牌、自动解析 Result 结构。
 * 只新增本模块文件，不修改 api/http.js。
 */

export const schoolOptions = (keyword = '') =>
  request(`/school/options${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}`)

export const recommendSchools = (body) =>
  request('/school/recommend', { method: 'POST', body })

export const compareSchools = (body) =>
  request('/school/compare', { method: 'POST', body })
/*发给后端*/
export const reportEvent = (body) =>
  request('/school/events', { method: 'POST', body })

export const heatRanking = (limit = 10) =>
  request(`/school/heat/ranking?limit=${limit}`)

export const heatRegions = (limit = 8) =>
  request(`/school/heat/regions?limit=${limit}`)

export const heatTrend = (school, minutes = 60) =>
  request(`/school/heat/trend?school=${encodeURIComponent(school)}&minutes=${minutes}`)

export const behaviorProfile = (userId) =>
  request(`/school/heat/profile/${userId}`)

export const historyViews = (userId, limit = 10) =>
  request(`/school/heat/history?userId=${encodeURIComponent(userId)}&limit=${encodeURIComponent(limit)}`)

export const heatRuntime = () =>
  request('/school/heat/runtime')

export const policyList = (noticeType = '') =>
  request(`/policies${noticeType ? `?noticeType=${encodeURIComponent(noticeType)}` : ''}`)

export const mySubscriptions = (userId) =>
  request(`/policies/subscriptions?userId=${userId}`)

export const subscribe = (body) =>
  request('/policies/subscriptions', { method: 'POST', body })

export const unsubscribe = (id, userId) =>
  request(`/policies/subscriptions/${id}?userId=${userId}`, { method: 'DELETE' })

export const eventLogConfig = () => request('/school/event-log-config')

export const updateEventLogConfig = (body) =>
  request('/school/event-log-config', { method: 'PUT', body })

/* ================= 运行链路（双引擎 + 日志） ================= */

/** 链路总览：Kafka、Spring 微批、Flink 作业、日志缓冲 */
export const pipelineStatus = () => request('/school/pipeline/status')

/** Flink 最近窗口结果，按时间倒序 */
export const flinkWindows = (limit = 5) =>
  request(`/school/pipeline/windows?limit=${limit}`)

/** 内存缓冲里的结构化日志，可过滤事件类型与级别 */
export const pipelineLogs = ({ limit = 120, eventType = '', level = '' } = {}) => {
  const query = new URLSearchParams({ limit: String(limit) })
  if (eventType) {
    query.set('eventType', eventType)
  }
  if (level) {
    query.set('level', level)
  }
  return request(`/school/pipeline/logs?${query.toString()}`)
}
