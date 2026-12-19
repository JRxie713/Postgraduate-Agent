import { request } from '../../api/http'

/**
 * 成员 1 · 上层搜索能力接口封装
 * 全文检索（关键词高亮 + 拼音错别字容错）/ 搜索联想 / 语义搜索
 *
 * 统一走项目现有 request()：自动带 Bearer 令牌、解析 Result 结构。
 * 返回值形如 { code, message, data }，前端以 code === 200 判断成功。
 */

export const searchAll = (keyword, { docType = '', page = 1, size = 10 } = {}) => {
  const qs = new URLSearchParams()
  if (keyword) qs.set('keyword', keyword)
  if (docType) qs.set('docType', docType)
  qs.set('page', page)
  qs.set('size', size)
  return request(`/search?${qs.toString()}`)
}

export const searchSuggest = (keyword, limit = 8) =>
  request(`/search/suggest?keyword=${encodeURIComponent(keyword || '')}&limit=${limit}`)

export const searchSemantic = (keyword, { page = 1, size = 10 } = {}) => {
  const qs = new URLSearchParams()
  qs.set('keyword', keyword || '')
  qs.set('page', page)
  qs.set('size', size)
  return request(`/search/semantic?${qs.toString()}`)
}

export const searchTypes = () => request('/search/types')
