import { request } from '../../api/http'

export const learningSummary = (days = 7, month = '') =>
  request(`/learning/summary?days=${days}${month ? `&month=${encodeURIComponent(month)}` : ''}`)
export const currentSession = () => request('/learning/sessions/current')
export const startSession = (body) => request('/learning/sessions', { method: 'POST', body })
export const sessionAction = (sessionId, ownerToken, action, keepalive = false) =>
  request('/learning/sessions/action', {
    method: 'POST',
    body: { sessionId, ownerToken, action },
    keepalive
  })
export const saveGoal = (minutes) => request('/learning/goal', { method: 'PUT', body: { minutes } })

export const sourceNames = { PRACTICE: '日常练习', INTERVIEW: '复试训练', MOCK: '独立模考' }
export function duration(seconds = 0) {
  const total = Math.max(0, Math.floor(Number(seconds)))
  return `${String(Math.floor(total / 3600)).padStart(2, '0')}:${String(Math.floor((total % 3600) / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`
}
