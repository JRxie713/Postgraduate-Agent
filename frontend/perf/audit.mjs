import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import lighthouse from 'lighthouse'
import { launch } from 'chrome-launcher'
import puppeteer from 'puppeteer-core'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const outputDir = path.join(root, 'perf', 'results')
const args = process.argv.slice(2)
const arg = (name, fallback = '') => {
  const inline = args.find((value) => value.startsWith(`--${name}=`))
  if (inline) return inline.slice(name.length + 3)
  const index = args.indexOf(`--${name}`)
  return index >= 0 ? args[index + 1] || fallback : fallback
}
const baseUrl = arg('url', process.env.PERF_BASE_URL || 'http://127.0.0.1:4173').replace(/\/+$/, '')
const label = (arg('label', 'audit').replace(/[^a-zA-Z0-9_-]/g, '-') || 'audit')
const runs = Math.max(1, Number(arg('runs', '1')) || 1)
const devices = arg('devices', 'desktop,mobile').split(',').filter((x) => ['desktop', 'mobile'].includes(x))
const pages = [
  { id: 'login', hash: '', title: '', public: true },
  { id: 'plan', hash: '#plan', title: '学习计划', roles: ['STUDENT', 'TEACHER'] },
  { id: 'assistant', hash: '#assistant', title: 'AI 导学助手', roles: ['STUDENT'] },
  { id: 'practice', hash: '#practice', title: '日常练习', roles: ['STUDENT'] },
  { id: 'interview', hash: '#interview', title: '复试面试', roles: ['STUDENT'] },
  { id: 'chat', hash: '#chat', title: '实时消息' },
  { id: 'checkin', hash: '#checkin', title: '学习中心', roles: ['STUDENT'] },
  { id: 'policy', hash: '#policy', title: '政策资讯' },
  { id: 'search', hash: '#search', title: '全文搜索' },
  { id: 'mock', hash: '#mock', title: '独立模考' },
  { id: 'schoolAnalytics', hash: '#schoolAnalytics', title: '智能择校' },
  { id: 'user', hash: '#user', title: '用户管理', roles: ['ADMIN'] },
  { id: 'rbac', hash: '#rbac', title: '权限组', roles: ['ADMIN'] },
  { id: 'dashboard', hash: '#dashboard', title: '平台管理', roles: ['ADMIN'] }
]
const pageById = new Map(pages.map((page) => [page.id, page]))
const requested = arg('pages', process.env.PERF_PAGES || '')
const selected = requested && requested !== 'all'
  ? requested.split(',').map((id) => pageById.get(id.trim())).filter(Boolean)
  : null
const unknownPages = requested && requested !== 'all'
  ? requested.split(',').filter((id) => !pageById.has(id.trim()))
  : []
if (unknownPages.length) throw new Error(`未知页面: ${unknownPages.join(', ')}`)
if (!devices.length) throw new Error('--devices 只能包含 desktop,mobile')

const solutions = {
  'unused-css-rules': '按业务页异步加载组件和样式，避免登录页加载整个工作台；保留全局 tokens，避免重复引入。',
  'unused-javascript': '使用 defineAsyncComponent 和 Vite 动态 import 按页面拆包；图表库只在图表页加载。',
  'render-blocking-resources': '保持入口 HTML 精简，使用模块脚本和异步页面；不要在首屏引入非必要第三方脚本。',
  'total-byte-weight': '减少首屏模块、图片和重复依赖；生产构建后检查 chunk 体积并启用 gzip/brotli。',
  'bootup-time': '减少首屏同步初始化和深层响应式监听；流式文本用 requestAnimationFrame 合并渲染。',
  'mainthread-work-breakdown': '把非当前面板的定时器、事件监听和请求暂停或卸载，避免隐藏页面持续占用主线程。',
  'server-response-time': '检查生产反向代理、后端聚合接口和缓存；不要用地开发服务器数据作为性能结论。',
  'dom-size': '长列表采用后端分页或虚拟列表；隐藏页不提前创建完整 DOM。'
}
const metric = (lhr, id) => lhr.audits[id]?.numericValue ?? null
const rounded = (value, digits = 0) => value == null ? null : Number(value.toFixed(digits))
const median = (values) => {
  const sorted = values.filter((x) => x != null).sort((a, b) => a - b)
  if (!sorted.length) return null
  const middle = Math.floor(sorted.length / 2)
  return sorted.length % 2 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2
}
const escapeHtml = (value) => String(value ?? '').replace(/[&<>"']/g, (char) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[char]))

function chromePath() {
  if (process.env.CHROME_PATH) return process.env.CHROME_PATH
  const candidates = [
    'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    '/usr/bin/google-chrome',
    '/usr/bin/chromium',
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'
  ]
  return candidates.find((candidate) => fs.existsSync(candidate))
}

async function resolveAuth() {
  const token = process.env.PERF_AUTH_TOKEN
  const username = process.env.PERF_USERNAME
  const password = process.env.PERF_PASSWORD
  if (!token && (!username || !password)) return null
  let accessToken = token
  let refreshToken = process.env.PERF_REFRESH_TOKEN || ''
  if (!accessToken) {
    const response = await fetch(`${baseUrl}/api/user/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ userName: username, pwd: password })
    })
    const result = await response.json()
    if (result.code !== 200 || !result.data?.accessToken) {
      throw new Error(`性能测试登录失败: ${result.message || `HTTP ${response.status}`}`)
    }
    accessToken = result.data.accessToken
    refreshToken = result.data.refreshToken || ''
  }
  const response = await fetch(`${baseUrl}/api/user/current`, { headers: { Authorization: `Bearer ${accessToken}` } })
  const result = await response.json().catch(() => ({}))
  if (!response.ok || result.code !== 200 || !result.data?.userRole) {
    throw new Error(`登录态校验失败: ${result.message || `HTTP ${response.status}`}`)
  }
  return { accessToken, refreshToken, role: result.data.userRole }
}

async function assertPage(page, expected) {
  const state = await page.evaluate(() => ({
    hash: location.hash,
    title: document.querySelector('.crumb strong')?.textContent?.trim() || ''
  }))
  if (expected.public && state.title) throw new Error(`公开页被工作台覆盖: ${state.title}`)
  if (!expected.public && (state.hash !== expected.hash || state.title !== expected.title)) {
    throw new Error(`页面未进入目标状态: ${state.hash || '(无 hash)'} / ${state.title || '(未显示工作台)'}`)
  }
}

function lighthouseOptions(port, device) {
  const desktop = device === 'desktop'
  return {
    port,
    onlyCategories: ['performance'],
    output: ['json', 'html'],
    logLevel: 'error',
    disableStorageReset: true,
    formFactor: device,
    screenEmulation: desktop
      ? { mobile: false, width: 1350, height: 940, deviceScaleFactor: 1, disabled: false }
      : { mobile: true, width: 390, height: 844, deviceScaleFactor: 2, disabled: false },
    throttling: desktop
      ? { rttMs: 40, throughputKbps: 10240, cpuSlowdownMultiplier: 1 }
      : { rttMs: 150, throughputKbps: 1638.4, cpuSlowdownMultiplier: 4 }
  }
}

function collectIssues(lhr) {
  return Object.entries(lhr.audits)
    .filter(([id, audit]) => solutions[id] && audit.score !== 1 && (audit.numericValue > 0 || audit.score < 0.9))
    .map(([id, audit]) => ({ id, title: audit.title, displayValue: audit.displayValue || '', solution: solutions[id] }))
}

function collectMetrics(lhr) {
  return {
    score: Math.round((lhr.categories.performance.score || 0) * 100),
    fcp: rounded(metric(lhr, 'first-contentful-paint')),
    lcp: rounded(metric(lhr, 'largest-contentful-paint')),
    tbt: rounded(metric(lhr, 'total-blocking-time')),
    cls: rounded(metric(lhr, 'cumulative-layout-shift'), 3),
    speedIndex: rounded(metric(lhr, 'speed-index')),
    transferKiB: rounded((metric(lhr, 'total-byte-weight') || 0) / 1024, 1),
    mainThread: rounded(metric(lhr, 'mainthread-work-breakdown')),
    bootup: rounded(metric(lhr, 'bootup-time'))
  }
}

async function auditOne(page, device, run, auth) {
  const chrome = await launch({
    chromePath: chromePath(),
    chromeFlags: ['--headless=new', '--no-sandbox', '--disable-gpu', '--disable-dev-shm-usage']
  })
  let browser
  let tab
  try {
    browser = await puppeteer.connect({ browserURL: `http://127.0.0.1:${chrome.port}`, defaultViewport: null })
    tab = await browser.newPage()
    if (!page.public) {
      await tab.goto(`${baseUrl}/`, { waitUntil: 'load' })
      await tab.evaluate((accessToken, refreshToken) => {
        localStorage.setItem('accessToken', accessToken)
        localStorage.setItem('refreshToken', refreshToken)
      }, auth.accessToken, auth.refreshToken)
    }
    const target = new URL(baseUrl)
    target.hash = page.hash
    const result = await lighthouse(target.toString(), lighthouseOptions(chrome.port, device), undefined, tab)
    const lhr = result.lhr
    const reports = Array.isArray(result.report) ? result.report : [result.report]
    const stem = `${label}-${page.id}-${device}-run${run}`
    fs.writeFileSync(path.join(outputDir, `${stem}.json`), JSON.stringify(lhr, null, 2))
    if (reports[1]) fs.writeFileSync(path.join(outputDir, `${stem}.html`), reports[1])
    if (lhr.runtimeError) throw new Error(`Lighthouse 页面运行错误: ${lhr.runtimeError.message || lhr.runtimeError.code || '未知错误'}`)
    await assertPage(tab, page)
    return { metrics: collectMetrics(lhr), issues: collectIssues(lhr), report: `${stem}.html`, finalUrl: lhr.finalDisplayedUrl || target.toString() }
  } finally {
    if (tab) await tab.close()
    if (browser) await browser.disconnect()
    await chrome.kill()
  }
}

function reportHtml(summary) {
  const rows = summary.results.map((item) => `<tr><td>${escapeHtml(item.page)}</td><td>${escapeHtml(item.device)}</td><td>${item.metrics.score ?? '-'}</td><td>${item.metrics.fcp ?? '-'} ms</td><td>${item.metrics.lcp ?? '-'} ms</td><td>${item.metrics.tbt ?? '-'} ms</td><td>${item.metrics.cls ?? '-'}</td><td>${item.metrics.transferKiB ?? '-'} KiB</td><td><a href="${escapeHtml(item.report)}">原始报告</a></td></tr>`).join('')
  const issues = summary.results.flatMap((item) => item.issues.map((issue) => `<li><b>${escapeHtml(item.page)} / ${escapeHtml(issue.title)}</b> ${escapeHtml(issue.displayValue)}<br><span>${escapeHtml(issue.solution)}</span></li>`)).join('')
  const failures = summary.failures.map((item) => `<li><b>${escapeHtml(item.page)} / ${escapeHtml(item.device)}</b>：${escapeHtml(item.error)}</li>`).join('')
  return `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>页面效率测试 · ${escapeHtml(label)}</title><style>body{font:14px/1.7 system-ui,"Microsoft YaHei";max-width:1400px;margin:32px auto;padding:0 20px;color:#1f2937}table{border-collapse:collapse;width:100%;margin:20px 0}th,td{padding:9px;border:1px solid #dbe2ea;text-align:left}th{background:#f1f5f9}li{margin:12px 0}span{color:#526174}small{color:#64748b}</style><h1>页面效率测试 · ${escapeHtml(label)}</h1><p>工具：Lighthouse（生产预览）；地址：${escapeHtml(baseUrl)}；每页运行 ${runs} 次，表中为多次运行的中位数。</p><table><thead><tr><th>页面</th><th>设备</th><th>性能分</th><th>FCP</th><th>LCP</th><th>TBT</th><th>CLS</th><th>传输量</th><th>证据</th></tr></thead><tbody>${rows}</tbody></table><h2>失败页面</h2><ul>${failures || '<li>无</li>'}</ul><h2>发现的问题与解决方案</h2><ul>${issues || '<li>本次没有达到报告阈值的性能问题；仍需结合真实账号、数据和网络环境复测。</li>'}</ul><h2>跳过页面</h2><p>${summary.skipped.length ? summary.skipped.map(escapeHtml).join('；') : '无'}</p><small>性能分受本机、浏览器、数据和网络影响；比较前后结果时必须使用相同命令和环境。测试账号、密码、令牌不写入报告。</small></html>`
}

fs.mkdirSync(outputDir, { recursive: true })
const auth = await resolveAuth()
const toRun = (selected || (auth ? pages : pages.filter((page) => page.public)))
  .filter((page) => page.public || auth)
const skipped = (selected || pages).filter((page) => !toRun.includes(page)).map((page) => `${page.id}（需要测试账号或匹配角色）`)
if (!toRun.length) throw new Error('没有可测试页面。受保护页面请设置 PERF_USERNAME/PERF_PASSWORD 或 PERF_AUTH_TOKEN。')
const results = []
const failures = []
for (const page of toRun) {
  if (auth?.role && page.roles && !page.roles.includes(auth.role)) {
    skipped.push(`${page.id}（当前账号角色 ${auth.role}，需要 ${page.roles.join(' / ')}）`)
    continue
  }
  for (const device of devices) {
    try {
      const attempts = []
      for (let run = 1; run <= runs; run++) {
        console.log(`[Lighthouse] ${page.id} / ${device} / ${run}`)
        attempts.push(await auditOne(page, device, run, auth))
      }
      const first = attempts[0]
      const metrics = Object.fromEntries(Object.keys(first.metrics).map((key) => [key, rounded(median(attempts.map((attempt) => attempt.metrics[key])), key === 'cls' || key === 'transferKiB' ? 3 : 0)]))
      results.push({ page: page.id, device, metrics, issues: [...new Map(attempts.flatMap((attempt) => attempt.issues).map((issue) => [issue.id, issue])).values()], report: first.report, finalUrl: first.finalUrl })
    } catch (error) {
      const message = error instanceof Error ? error.message : String(error)
      failures.push({ page: page.id, device, error: message })
      console.error(`[失败] ${page.id} / ${device}：${message}`)
    }
  }
}
const summary = { tool: 'Lighthouse', generatedAt: new Date().toISOString(), baseUrl, label, runs, results, failures, skipped: [...new Set(skipped)] }
fs.writeFileSync(path.join(outputDir, `${label}-summary.json`), JSON.stringify(summary, null, 2))
fs.writeFileSync(path.join(outputDir, `${label}-summary.html`), reportHtml(summary))
console.table(results.map((item) => ({ page: item.page, device: item.device, score: item.metrics.score, FCP: item.metrics.fcp, LCP: item.metrics.lcp, TBT: item.metrics.tbt, CLS: item.metrics.cls, KiB: item.metrics.transferKiB })))
if (skipped.length) console.log(`跳过：${[...new Set(skipped)].join('；')}`)
if (failures.length) {
  console.error(`失败：${failures.map((item) => `${item.page} / ${item.device}`).join('；')}`)
  process.exitCode = 1
}
console.log(`报告：${path.join(outputDir, `${label}-summary.html`)}`)
