import { request, TOKEN_KEY } from '../../api/http'

const BASE = '/api'

/** 模考试卷列表 */
export const listMockPapers = () => request('/mock/papers')

/** 开始考试（进行中记录直接续考，已到期记录用于结算） */
export const startMockExam = (paperId) =>
  request('/mock/exams/start', { method: 'POST', body: { paperId } })

/** 自动保存答案 */
export const saveMockAnswer = (examId, questionId, userAnswer, keepalive = false) =>
  request(`/mock/exams/${examId}/answers`, {
    method: 'PUT',
    body: { questionId, userAnswer },
    keepalive
  })

/** 主观题上传文字或图片（图片由后端 OCR） */
export async function uploadSubjective(examId, { questionId, text = '', file = null } = {}) {
  const form = new FormData()
  form.append('questionId', questionId)
  if (text) form.append('text', text)
  if (file) form.append('file', file)
  const headers = {}
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) headers.Authorization = `Bearer ${token}`
  try {
    const res = await fetch(`${BASE}/mock/exams/${examId}/subjective-upload`, {
      method: 'POST',
      headers,
      body: form
    })
    return await res.json()
  } catch {
    return { code: 0, message: '无法连接后端服务，图片上传失败' }
  }
}

/** 交卷 */
export const submitMockExam = (examId) =>
  request(`/mock/exams/${examId}/submit`, { method: 'POST' })

/** 成绩报告 */
export const getMockReport = (examId) => request(`/mock/exams/${examId}/report`)

/** 历史模考记录 */
export const getMockHistory = () => request('/mock/exams/history')
