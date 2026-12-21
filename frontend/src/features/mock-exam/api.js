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

// ===== 教师端试卷管理（mock:manage） =====

/** 全部试卷，含草稿与已下架 */
export const listAdminPapers = () => request('/mock/admin/papers')

/** 试卷详情（含题目、答案与解析） */
export const getAdminPaper = (id) => request(`/mock/admin/papers/${id}`)

/** 新建试卷（默认草稿，不进入学生端列表） */
export const createAdminPaper = (payload) =>
  request('/mock/admin/papers', { method: 'POST', body: payload })

/** 编辑试卷与题目 */
export const updateAdminPaper = (id, payload) =>
  request(`/mock/admin/papers/${id}`, { method: 'PUT', body: payload })

/** 发布试卷 */
export const publishAdminPaper = (id) =>
  request(`/mock/admin/papers/${id}/publish`, { method: 'POST' })

/** 下架试卷 */
export const unpublishAdminPaper = (id) =>
  request(`/mock/admin/papers/${id}/unpublish`, { method: 'POST' })

/** 删除试卷；force=true 时连同该卷的模考记录与成绩一起删除 */
export const deleteAdminPaper = (id, force = false) =>
  request(`/mock/admin/papers/${id}${force ? '?force=true' : ''}`, { method: 'DELETE' })

/** 上传 Word/PDF/txt 试卷，自动拆成题目草稿（只回填编辑器，不入库） */
export async function parseAdminPaperFile(file) {
  const form = new FormData()
  form.append('file', file)
  const headers = {}
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) headers.Authorization = `Bearer ${token}`
  try {
    const res = await fetch(`${BASE}/mock/admin/papers/parse`, {
      method: 'POST',
      headers,
      body: form
    })
    return await res.json()
  } catch {
    return { code: 0, message: '无法连接后端服务，文件上传失败' }
  }
}
