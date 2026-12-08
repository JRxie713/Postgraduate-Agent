import { reportEvent } from './api'

/**
 * 第 5 组埋点工具
 *
 * 事件口径：
 *   VIEW         打开 / 点击院校卡片
 *   SEARCH       提交择校条件或搜索框
 *   FAVORITE     收藏院校
 *   UNFAVORITE   取消收藏
 *   COMPARE      把院校加入对比
 *   POLICY_CLICK 点击政策标题
 *   STAY         页面 / 弹层停留，携带 durationMs
 *
 * 所有埋点都是「旁路」：失败只吞掉异常，绝不阻断页面交互。
 */

const PAGE = 'school-analytics'

function base(userId, page) {
  return {
    userId,
    page: page || PAGE,
    source: 'web',
    extra: JSON.stringify({ ts: Date.now(), route: window.location.hash || window.location.pathname })
  }
}

export function track(userId, eventType, payload = {}, page = PAGE) {
  if (!userId) {
    return
  }
  /*组合数据包*/
  const body = { ...base(userId, page), ...payload, eventType }
  /*api*/
  reportEvent(body).catch(() => {})
}

/**
 * 离开页面时的停留埋点
 *
 * 页面卸载后普通 fetch 会被浏览器取消，这里用 keepalive + 令牌头单独发一次。
 */
/*把收到的参数拼成一个对象*/
export function trackStayOnLeave(userId, durationMs, schoolName = '', page = PAGE) {
  if (!userId || !durationMs || durationMs < 1000) {
    return
  }
  const token = localStorage.getItem('accessToken')
  const payload = JSON.stringify({
    ...base(userId, page),
    eventType: 'STAY',
    schoolName,
    durationMs
  })
  try {
    fetch('/api/school/events', {
      method: 'POST',
      keepalive: true,
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {})
      },
      body: payload
    }).catch(() => {})
  } catch {
    // 忽略卸载阶段的异常
  }
}

/**
 * 停留计时器：open() 开始计时，close() 结束并上报，返回毫秒数
 */
export function createDwell(userId, schoolGetter, page = PAGE) {
  let startedAt = 0
  return {
    open() {
      startedAt = Date.now()
    },
    close() {
      if (!startedAt) {
        return 0
      }
      const duration = Date.now() - startedAt
      startedAt = 0
      const school = typeof schoolGetter === 'function' ? schoolGetter() : schoolGetter
      trackStayOnLeave(userId, duration, school || '', page)
      return duration
    }
  }
}
