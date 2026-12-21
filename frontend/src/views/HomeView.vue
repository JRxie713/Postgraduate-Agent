<script setup>
import { computed, defineAsyncComponent, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { createUser, currentUser, deleteUser, logout, updateUser, userList } from '../api/auth'
import StateBlock from '../components/StateBlock.vue'
import { chat, connect as connectChat, disconnect as disconnectChat } from '../chat/store'
import {
  createPlan,
  createPlanTask,
  createPolicy,
  deletePlan,
  deletePlanTask,
  myPlans,
  policyList,
  updateTaskStatus
} from '../api/study'
import { REFRESH_KEY, TOKEN_KEY } from '../api/http'
import { mySubscriptions, subscribe, unsubscribe } from '../features/school-analytics/api'
import { track } from '../features/school-analytics/track'
import {
  createGroup,
  deleteGroup,
  getUserGroups,
  groupList,
  myPermissions,
  permissionCatalog,
  saveUserGroups,
  updateGroup
} from '../api/rbac'

// 业务页面按需下载；公共布局和学习计划仍保留在工作台 chunk。
const AssistantPage = defineAsyncComponent(() => import('../features/assistant/AssistantPage.vue'))
const PracticeView = defineAsyncComponent(() => import('../features/practice/PracticeView.vue'))
const InterviewPanel = defineAsyncComponent(() => import('./InterviewPanel.vue'))
const ChatPanel = defineAsyncComponent(() => import('../components/chat/ChatPanel.vue'))
const LearningCenter = defineAsyncComponent(() => import('../features/learning/LearningCenter.vue'))
const MockExamHome = defineAsyncComponent(() => import('../features/mock-exam/MockExamHome.vue'))
const SchoolAnalyticsPage = defineAsyncComponent(() => import('../features/school-analytics/SchoolAnalyticsPage.vue'))
const SearchPage = defineAsyncComponent(() => import('../features/search/SearchPage.vue'))
const AdminPlatformPanel = defineAsyncComponent(() => import('./AdminPlatformPanel.vue'))

const emit = defineEmits(['logout'])

const tab = ref('plan')
const user = ref(null)
const message = ref('')
const planSuccessMessage = ref('')

// 面包屑：当前模块标题，告诉用户自己在哪里（导航原则）
const TAB_TITLES = {
  plan: '学习计划',
  assistant: 'AI 导学助手',
  practice: '日常练习',
  interview: '复试面试',
  chat: '实时消息',
  checkin: '学习中心',
  policy: '政策资讯',
  search: '全文搜索',
  mock: '独立模考',
  schoolAnalytics: '智能择校',
  user: '用户管理',
  rbac: '权限组',
  dashboard: '平台管理'
}
const tabNames = new Set(Object.keys(TAB_TITLES))
function readHashTab() {
  const name = window.location.hash.slice(1)
  return tabNames.has(name) ? name : ''
}
const initialTab = readHashTab()
if (initialTab) tab.value = initialTab
function syncHashTab() {
  const next = readHashTab()
  if (next && next !== tab.value) tab.value = next
}
watch(tab, (next) => {
  if (tabNames.has(next) && window.location.hash !== `#${next}`) {
    window.history.replaceState(null, '', `#${next}`)
  }
  if (user.value && permissionsReady.value) loadTabData(next)
})
const currentTitle = computed(() => tab.value === 'dashboard' && isStudent.value ? '学习中心' : TAB_TITLES[tab.value] || '工作台')

// ===== 布局：侧栏折叠（记忆到本地） =====
const sidebarCollapsed = ref(localStorage.getItem('ui:sidebarCollapsed') === '1')
function toggleSidebar() {
  sidebarCollapsed.value = !sidebarCollapsed.value
  localStorage.setItem('ui:sidebarCollapsed', sidebarCollapsed.value ? '1' : '0')
}

// ===== 新建计划弹窗 =====
const planModalOpen = ref(false)
const modalError = ref('')
function openPlanModal() {
  message.value = ''
  modalError.value = ''
  newPlan.value = { planCycle: '本周', startDate: '', endDate: '' }
  planModalOpen.value = true
}
function closePlanModal() {
  if (saving.value) return
  planModalOpen.value = false
  modalError.value = ''
}

// ===== 学习计划统计（全部来自真实数据） =====
const planStats = computed(() => {
  let total = 0
  let done = 0
  for (const plan of plans.value) {
    total += Number(plan.taskTotal || 0)
    done += Number(plan.taskDone || 0)
  }
  return {
    planCount: plans.value.filter(plan => plan.planStatus !== 'COMPLETED').length,
    taskTotal: total,
    taskDone: done,
    rate: total ? Math.round((done / total) * 100) : 0
  }
})

// ===== 学习日历（标记任务截止日，数据来自计划任务） =====
function localDateKey(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}
const todayKey = localDateKey(new Date())
const calendarCursor = ref(new Date(new Date().getFullYear(), new Date().getMonth(), 1))
const calendarTitle = computed(() => `${calendarCursor.value.getFullYear()} 年 ${calendarCursor.value.getMonth() + 1} 月`)
const taskDueDates = computed(() => {
  const dates = new Map()
  for (const plan of plans.value) {
    for (const task of plan.tasks || []) {
      if (!task.dueDate) continue
      const key = String(task.dueDate).slice(0, 10)
      dates.set(key, (dates.get(key) || 0) + 1)
    }
  }
  return dates
})
const calendarCells = computed(() => {
  const year = calendarCursor.value.getFullYear()
  const month = calendarCursor.value.getMonth()
  const firstWeekday = new Date(year, month, 1).getDay()
  const daysInMonth = new Date(year, month + 1, 0).getDate()
  const cells = []
  for (let i = 0; i < firstWeekday; i += 1) {
    cells.push({ key: `blank-${i}`, blank: true })
  }
  for (let day = 1; day <= daysInMonth; day += 1) {
    const key = `${year}-${String(month + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`
    cells.push({
      key,
      day,
      isToday: key === todayKey,
      taskCount: taskDueDates.value.get(key) || 0
    })
  }
  return cells
})
function shiftMonth(step) {
  calendarCursor.value = new Date(calendarCursor.value.getFullYear(), calendarCursor.value.getMonth() + step, 1)
}

// ===== 学习计划 =====
const plans = ref([])
const planFilter = ref('all')
const filteredPlans = computed(() => plans.value.filter(plan => planFilter.value === 'all' || (planFilter.value === 'completed' ? plan.planStatus === 'COMPLETED' : plan.planStatus !== 'COMPLETED')))
const todayTasks = computed(() => plans.value.flatMap(plan => (plan.tasks || []).filter(task => task.taskStatus !== 'DONE' && String(task.dueDate || '').slice(0, 10) === todayKey)))
const planLoading = ref(false)
const newPlan = ref({ planCycle: '本周', startDate: '', endDate: '' })
const taskDrafts = ref({})
const saving = ref(false)

// ===== 政策资讯 =====
const policies = ref([])
const policyLoading = ref(false)
const policyType = ref('')
const policyTypes = ['', '招生', '考试', '政策', '院校']
const policyPage = ref(1)
const policyPageSize = ref(4)
const policyTotal = ref(0)
const policyTotalPages = computed(() => Math.max(1, Math.ceil(policyTotal.value / policyPageSize.value)))
const policyPageItems = computed(() => {
  const total = policyTotalPages.value
  if (total <= 7) return Array.from({ length: total }, (_, index) => index + 1)

  const items = [1]
  const start = Math.max(2, policyPage.value - 1)
  const end = Math.min(total - 1, policyPage.value + 1)
  if (start > 2) items.push('start-gap')
  for (let item = start; item <= end; item += 1) items.push(item)
  if (end < total - 1) items.push('end-gap')
  items.push(total)
  return items
})

// ===== 用户管理（管理员） =====
const users = ref([])
const userLoading = ref(false)
const userTotal = ref(0)
const userPage = ref(1)
const userPageSize = 10
const userKeyword = ref('')
const userRoleFilter = ref('')
const creatingUser = ref(false)
const newUser = ref({ userName: '', pwd: '', realName: '', userRole: 'TEACHER', phone: '', email: '' })

// ===== 资讯发布（教师 / 管理员） =====
const policyForm = ref({ title: '', noticeType: '招生', noticeSource: '研招网', effectTime: '', subTags: '' })
const publishing = ref(false)

// ===== 政策订阅（订阅关系存 school_subscription，与政策资讯同页） =====
const subscriptions = ref([])
const subForm = reactive({ subscribeType: 'POLICY_TYPE', targetKey: '' })
const subMessage = ref('')
const currentUserId = () => (user.value && user.value.id) || null

async function loadSubscriptions() {
  if (!currentUserId()) return
  const res = await mySubscriptions(currentUserId())
  if (res.code === 200) {
    subscriptions.value = res.data || []
  }
}

async function doSubscribe() {
  if (!currentUserId()) {
    subMessage.value = '请先登录后再订阅'
    return
  }
  if (!subForm.targetKey) {
    subMessage.value = '请填写订阅目标'
    return
  }
  const res = await subscribe({
    userId: currentUserId(),
    subscribeType: subForm.subscribeType,
    targetKey: subForm.targetKey,
    noticeType: subForm.subscribeType === 'POLICY_TYPE' ? subForm.targetKey : null
  })
  if (res.code === 200) {
    subMessage.value = `订阅成功：${subForm.targetKey}`
    subForm.targetKey = ''
    loadSubscriptions()
  } else {
    subMessage.value = res.message || '订阅失败'
  }
}

function subscribeType(noticeType) {
  if (!noticeType) return
  subForm.subscribeType = 'POLICY_TYPE'
  subForm.targetKey = noticeType
  doSubscribe()
}

async function doUnsubscribe(id) {
  const res = await unsubscribe(id, currentUserId())
  if (res.code === 200) {
    subMessage.value = '已取消订阅'
    loadSubscriptions()
  } else {
    subMessage.value = res.message || '取消失败'
  }
}

function isSubscribedType(noticeType) {
  if (!noticeType) return false
  return subscriptions.value.some(item =>
    item.subscribeType === 'POLICY_TYPE' && item.targetKey === noticeType)
}

function typeLabel(type) {
  return { SCHOOL: '院校', REGION: '地区', POLICY_TYPE: '政策类型' }[type] || type
}

function clickPolicy(policy) {
  track(currentUserId(), 'POLICY_CLICK', { majorName: null, page: 'policy' }, 'policy')
  subMessage.value = `已记录政策点击：${policy.title}`
}

const roleText = (role) => ({ STUDENT: '学生', TEACHER: '教师', ADMIN: '管理员' }[role] || role || '学生')
const permissions = ref([])
const permissionsReady = ref(false)
const hasPerm = (key) => permissions.value.includes(key)
const isAdmin = computed(() => !!user.value && user.value.userRole === 'ADMIN')
const isStudent = computed(() => !!user.value && user.value.userRole === 'STUDENT')
const canPublishPolicy = computed(() => hasPerm('policy:create'))
const canViewUsers = computed(() => hasPerm('user:view'))
const canManageRbac = computed(() => hasPerm('rbac:manage'))

// ===== 权限组（禅道式 RBAC） =====
const rbacGroups = ref([])
const rbacCatalog = ref([])
const rbacLoaded = ref(false)
const editingGroup = ref({ id: null, name: '', description: '', status: 'NORMAL', privileges: [] })
const assigning = ref(false)
const assignUserId = ref('')
const assignGroupIds = ref([])

const todayText = computed(() => new Date().toLocaleDateString('zh-CN'))

const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '早上好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

function toDateTime(value) {
  return value ? `${value}T00:00:00` : null
}

function formatDate(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '未设置'
}

async function loadUser() {
  const data = await currentUser()
  if (data.code === 200) {
    user.value = data.data
    await loadPermissions()
    if (isAdmin.value && !initialTab) tab.value = 'policy'
  } else {
    message.value = data.message || '获取用户信息失败'
  }
}

async function loadPermissions() {
  const data = await myPermissions()
  permissions.value = data.code === 200 && data.data ? data.data.permissions || [] : []
  permissionsReady.value = true
  ensureTabAllowed()
}

/** tab 与权限点的对应关系：权限被收回时，菜单隐藏的同时把当前页切走 */
const TAB_PERMISSION = {
  schoolAnalytics: 'school:view',
  mock: 'mock:view',
  chat: 'chat:view',
  policy: 'policy:view',
  search: 'search:view',
  interview: 'interview:view'
}

const TAB_ROLES = {
  plan: ['STUDENT', 'TEACHER'],
  assistant: ['STUDENT'],
  practice: ['STUDENT'],
  interview: ['STUDENT'],
  checkin: ['STUDENT'],
  dashboard: ['ADMIN', 'STUDENT']
}
function tabRoleAllowed(name) {
  return !TAB_ROLES[name] || TAB_ROLES[name].includes(user.value?.userRole)
}

function ensureTabAllowed() {
  const need = TAB_PERMISSION[tab.value]
  const learningDenied = (tab.value === 'plan' || tab.value === 'checkin') && !hasPerm('checkin:view')
  if (!tabRoleAllowed(tab.value) || (need && !hasPerm(need)) || learningDenied) {
    tab.value = pickAllowedTab()
  }
}

/** 权限被收回或深链角色不匹配时，切换到当前角色可用的页面。 */
function pickAllowedTab() {
  const order = isAdmin.value
    ? ['dashboard', 'rbac', 'user', 'policy', 'search', 'chat']
    : ['schoolAnalytics', 'mock', 'policy', 'search', 'chat', 'assistant', 'practice', 'checkin', 'plan']
  for (const name of order) {
    if (!tabRoleAllowed(name)) continue
    const need = TAB_PERMISSION[name] || ((name === 'plan' || name === 'checkin') ? 'checkin:view' : '')
    if (!need || hasPerm(need)) return name
  }
  return isAdmin.value ? 'dashboard' : 'policy'
}

async function loadPlans() {
  planLoading.value = true
  const data = await myPlans()
  if (data.code === 200) {
    plans.value = data.data || []
    for (const plan of plans.value) {
      if (!taskDrafts.value[plan.id]) {
        taskDrafts.value[plan.id] = { taskName: '', taskSubject: '政治', dueDate: '' }
      }
    }
  } else {
    message.value = data.message || '加载学习计划失败'
  }
  planLoading.value = false
}

async function submitPlan() {
  if (saving.value) return
  message.value = ''
  modalError.value = ''

  if (!newPlan.value.startDate || !newPlan.value.endDate) {
    modalError.value = '请选择计划的开始和结束日期'
    return
  }
  if (newPlan.value.endDate < newPlan.value.startDate) {
    modalError.value = '结束日期不能早于开始日期'
    return
  }

  saving.value = true
  try {
    const data = await createPlan({
      planCycle: newPlan.value.planCycle,
      startDate: toDateTime(newPlan.value.startDate),
      endDate: toDateTime(newPlan.value.endDate)
    })
    if (data.code === 200) {
      planSuccessMessage.value = '学习计划创建成功，可以开始添加任务了'
      planModalOpen.value = false
      await loadPlans()
    } else {
      modalError.value = data.message || '创建失败，请稍后再试'
    }
  } catch {
    modalError.value = '网络异常，计划没有保存成功'
  } finally {
    saving.value = false
  }
}

async function addTask(planId) {
  const draft = taskDrafts.value[planId]
  if (!draft || !draft.taskName.trim()) {
    message.value = '请填写任务名称'
    return
  }
  const data = await createPlanTask({
    planId,
    taskName: draft.taskName.trim(),
    taskSubject: draft.taskSubject,
    dueDate: toDateTime(draft.dueDate)
  })
  if (data.code === 200) {
    draft.taskName = ''
    draft.dueDate = ''
    await loadPlans()
  } else {
    message.value = data.message || '添加任务失败'
  }
}

async function toggleTask(task) {
  const next = task.taskStatus === 'DONE' ? 'TODO' : 'DONE'
  const data = await updateTaskStatus(task.id, next)
  if (data.code === 200) {
    await loadPlans()
  } else {
    message.value = data.message || '更新任务状态失败'
  }
}

async function removeTask(task) {
  const data = await deletePlanTask(task.id)
  if (data.code === 200) {
    await loadPlans()
  } else {
    message.value = data.message || '删除任务失败'
  }
}

async function removePlan(plan) {
  const data = await deletePlan(plan.id)
  if (data.code === 200) {
    await loadPlans()
  } else {
    message.value = data.message || '删除计划失败'
  }
}

async function loadPolicies() {
  policyLoading.value = true
  const data = await policyList({
    page: policyPage.value,
    size: policyPageSize.value,
    noticeType: policyType.value
  })
  if (data.code === 200) {
    policies.value = (data.data && data.data.records) || []
    policyTotal.value = Number(data.data && data.data.total) || 0
  } else {
    message.value = data.message || '加载资讯失败'
  }
  policyLoading.value = false
}

function switchPolicyType(type) {
  policyType.value = type
  policyPage.value = 1
  loadPolicies()
}

function changePolicyPage(nextPage) {
  policyPage.value = Math.min(Math.max(nextPage, 1), policyTotalPages.value)
  loadPolicies()
}

function syncPolicyPageSize(reload = true) {
  const availableHeight = window.innerHeight - 310
  const nextSize = Math.min(6, Math.max(3, Math.floor(availableHeight / 150)))
  if (nextSize !== policyPageSize.value) {
    policyPageSize.value = nextSize
    policyPage.value = 1
    if (reload && tab.value === 'policy') loadPolicies()
  }
}

async function submitPolicy() {
  if (publishing.value) return
  if (!policyForm.value.title.trim()) {
    message.value = '请填写资讯标题'
    return
  }
  message.value = ''
  publishing.value = true
  try {
    const data = await createPolicy({
      title: policyForm.value.title.trim(),
      noticeType: policyForm.value.noticeType,
      noticeSource: policyForm.value.noticeSource,
      effectTime: policyForm.value.effectTime ? `${policyForm.value.effectTime}T00:00:00` : null,
      subTags: policyForm.value.subTags
    })
    if (data.code === 200) {
      message.value = '资讯发布成功'
      policyForm.value.title = ''
      policyForm.value.subTags = ''
      await loadPolicies()
    } else {
      message.value = data.message || '发布失败'
    }
  } finally {
    publishing.value = false
  }
}

async function loadUsers() {
  if (!canViewUsers.value) return
  userLoading.value = true
  const data = await userList({
    page: userPage.value,
    size: userPageSize,
    keyword: userKeyword.value,
    role: userRoleFilter.value
  })
  if (data.code === 200 && data.data) {
    users.value = data.data.records || []
    userTotal.value = data.data.total || 0
  } else {
    message.value = data.message || '加载用户列表失败'
  }
  userLoading.value = false
}

function switchUserRole(role) {
  userRoleFilter.value = role
  userPage.value = 1
  loadUsers()
}

async function submitNewUser() {
  if (creatingUser.value) return
  if (!newUser.value.userName.trim() || !newUser.value.pwd) {
    message.value = '请填写账号和初始密码'
    return
  }
  message.value = ''
  creatingUser.value = true
  try {
    const data = await createUser({
      userName: newUser.value.userName.trim(),
      pwd: newUser.value.pwd,
      realName: newUser.value.realName,
      userRole: newUser.value.userRole,
      phone: newUser.value.phone,
      email: newUser.value.email
    })
    if (data.code === 200) {
      message.value = `账号 ${data.data.userName} 创建成功，角色：${roleText(data.data.userRole)}`
      newUser.value = { userName: '', pwd: '', realName: '', userRole: 'TEACHER', phone: '', email: '' }
      userPage.value = 1
      await loadUsers()
    } else {
      message.value = data.message || '创建账号失败'
    }
  } finally {
    creatingUser.value = false
  }
}

async function changeUserRole(item, event) {
  const role = event.target.value
  const data = await updateUser(item.id, { userRole: role })
  if (data.code === 200) {
    message.value = `已将 ${item.userName} 的角色改为 ${roleText(role)}`
    await loadUsers()
  } else {
    message.value = data.message || '修改角色失败'
    await loadUsers()
  }
}

async function toggleUserStatus(item) {
  const next = item.userStatus === 'NORMAL' ? 'DISABLED' : 'NORMAL'
  const data = await updateUser(item.id, { userStatus: next })
  if (data.code === 200) {
    message.value = next === 'DISABLED' ? `已禁用 ${item.userName}` : `已启用 ${item.userName}`
    await loadUsers()
  } else {
    message.value = data.message || '修改状态失败'
  }
}

async function removeUser(item) {
  const data = await deleteUser(item.id)
  if (data.code === 200) {
    message.value = `已删除账号 ${item.userName}`
    await loadUsers()
  } else {
    message.value = data.message || '删除账号失败'
  }
}

function turnUserPage(delta) {
  const next = userPage.value + delta
  if (next < 1 || (next - 1) * userPageSize >= userTotal.value) return
  userPage.value = next
  loadUsers()
}

async function doLogout() {
  disconnectChat()
  await logout()
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(REFRESH_KEY)
  emit('logout')
}

// ===== 权限组管理 =====
async function loadRbac() {
  const [groups, catalog] = await Promise.all([groupList(), permissionCatalog()])
  if (groups.code === 200) {
    rbacGroups.value = groups.data || []
  } else {
    message.value = groups.message || '加载权限组失败'
  }
  if (catalog.code === 200) {
    rbacCatalog.value = catalog.data || []
  }
  rbacLoaded.value = true
}

function selectGroup(group) {
  editingGroup.value = {
    id: group.id,
    name: group.name,
    description: group.description || '',
    status: group.status || 'NORMAL',
    privileges: [...(group.privileges || [])]
  }
}

function resetGroupForm() {
  editingGroup.value = { id: null, name: '', description: '', status: 'NORMAL', privileges: [] }
}

function togglePriv(key) {
  const list = editingGroup.value.privileges
  const index = list.indexOf(key)
  if (index >= 0) {
    list.splice(index, 1)
  } else {
    list.push(key)
  }
}

async function submitGroup() {
  if (!editingGroup.value.name.trim()) {
    message.value = '请填写权限组名称'
    return
  }
  const payload = {
    name: editingGroup.value.name.trim(),
    description: editingGroup.value.description,
    status: editingGroup.value.status,
    privileges: editingGroup.value.privileges
  }
  const data = editingGroup.value.id
    ? await updateGroup(editingGroup.value.id, payload)
    : await createGroup(payload)
  if (data.code === 200) {
    message.value = `权限组「${payload.name}」已保存，相关用户重新登录后生效`
    await loadRbac()
    resetGroupForm()
  } else {
    message.value = data.message || '保存权限组失败'
  }
}

async function removeGroup(group) {
  if (!group.id) return
  const data = await deleteGroup(group.id)
  if (data.code === 200) {
    message.value = `已删除权限组「${group.name}」`
    await loadRbac()
    resetGroupForm()
  } else {
    message.value = data.message || '删除权限组失败'
  }
}

async function loadAssignGroups() {
  if (!assignUserId.value) {
    message.value = '请先填写用户 ID'
    return
  }
  const data = await getUserGroups(assignUserId.value)
  if (data.code === 200) {
    assignGroupIds.value = data.data || []
    message.value = `已读取用户 ${assignUserId.value} 的权限组`
  } else {
    message.value = data.message || '读取用户分组失败'
  }
}

async function submitAssign() {
  if (!assignUserId.value) {
    message.value = '请先填写用户 ID'
    return
  }
  assigning.value = true
  try {
    const data = await saveUserGroups(Number(assignUserId.value), assignGroupIds.value)
    message.value = data.code === 200
      ? `用户 ${assignUserId.value} 的权限组已更新，重新登录后生效`
      : data.message || '保存用户分组失败'
  } finally {
    assigning.value = false
  }
}

const loadedTabs = new Set()
async function loadTabData(name) {
  if (loadedTabs.has(name)) return
  loadedTabs.add(name)
  if (name === 'plan' && !isAdmin.value) await loadPlans()
  else if (name === 'policy') await Promise.all([loadPolicies(), loadSubscriptions()])
  else if (name === 'user' && canViewUsers.value) await loadUsers()
  else if (name === 'rbac' && canManageRbac.value) await loadRbac()
}

onMounted(async () => {
  syncPolicyPageSize(false)
  window.addEventListener('resize', syncPolicyPageSize)
  window.addEventListener('hashchange', syncHashTab)
  await loadUser()
  if (user.value && user.value.id) connectChat(user.value.id)
  await loadTabData(tab.value)
})

onUnmounted(() => {
  disconnectChat()
  window.removeEventListener('resize', syncPolicyPageSize)
  window.removeEventListener('hashchange', syncHashTab)
})
</script>

<template>
  <div class="home">
    <header class="topbar">
      <button
        class="collapse-btn"
        type="button"
        :aria-label="sidebarCollapsed ? '展开侧栏' : '折叠侧栏'"
        :title="sidebarCollapsed ? '展开侧栏' : '折叠侧栏'"
        @click="toggleSidebar"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <rect x="3" y="4" width="18" height="16" rx="3" />
          <path d="M9 4v16" />
        </svg>
      </button>

      <div class="brand-mini">
        <span class="brand-mark" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 3.2 20.5 7.6 12 12 3.5 7.6 12 3.2Z" />
            <path d="M4.5 12.4 12 16.2l7.5-3.8" />
          </svg>
        </span>
        <span class="brand-name">考研 AI 导学</span>
      </div>

      <nav class="crumb" aria-label="面包屑">
        <span class="crumb-root">工作台</span>
        <span class="crumb-sep" aria-hidden="true">/</span>
        <strong>{{ currentTitle }}</strong>
      </nav>

      <div class="topbar-right">
        <span v-if="user" class="user-chip">
          <span class="user-avatar" aria-hidden="true">{{ (user.realName || user.userName || '同').slice(0, 1) }}</span>
          <span class="user-meta">
            <b>{{ user.realName || user.userName }}</b>
            <em>{{ roleText(user.userRole) }}</em>
          </span>
        </span>
        <button class="ghost logout" type="button" @click="doLogout">退出登录</button>
      </div>
    </header>

    <div class="layout" :class="{ 'is-collapsed': sidebarCollapsed }">
      <aside class="side" :class="{ collapsed: sidebarCollapsed }">
        <div class="side-head">
          <span class="avatar" aria-hidden="true">{{ (user && (user.realName || user.userName) || '同').slice(0, 1) }}</span>
          <div class="side-id">
            <p class="eyebrow">{{ todayText }}</p>
            <p class="hello">{{ greeting }}，{{ user ? (user.realName || user.userName) : '同学' }}</p>
            <p class="sub">今天也把计划往前推一点</p>
          </div>
        </div>

        <button
          v-if="isStudent && (!permissionsReady || hasPerm('checkin:view'))"
          :class="['plan-entry', { active: tab === 'checkin' }]"
          type="button"
          title="学习中心"
          @click="tab = 'checkin'"
        >
          <span class="plan-entry-ico" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <rect x="3" y="3" width="18" height="18" rx="4" />
              <path d="M7 16v-4m5 4V8m5 8v-6" />
            </svg>
          </span>
          <span class="plan-entry-text">
            <span class="plan-entry-title">学习中心</span>
            <span class="plan-entry-desc">看投入 · 见成果</span>
          </span>
        </button>

        <button
          v-if="!isAdmin && (!permissionsReady || hasPerm('checkin:view'))"
          :class="['plan-entry', { active: tab === 'plan' }]"
          type="button"
          title="学习计划"
          @click="tab = 'plan'"
        >
          <span class="plan-entry-ico" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <rect x="4" y="5" width="16" height="16" rx="3" />
              <path d="M8 3v4M16 3v4M4 10h16" />
              <path d="M8.5 14.5l1.6 1.6 3.4-3.4" />
            </svg>
          </span>
          <span class="plan-entry-text">
            <span class="plan-entry-title">学习计划</span>
            <span class="plan-entry-desc">拆任务 · 看进度</span>
          </span>
        </button>

        <nav class="nav" :class="{ ready: permissionsReady }" aria-label="主导航">
          <div class="nav-group nav-group-core">
            <button
              v-if="canViewUsers"
              :class="['nav-item', 'nav-item-core', 'nav-item-admin', { active: tab === 'user' }]"
              type="button"
              @click="tab = 'user'"
            >
              <span class="nav-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8" r="3.6"/><path d="M4.8 20a7.2 7.2 0 0 1 14.4 0"/></svg></span>
              <span class="nav-text">
                <span class="nav-title">用户管理</span>
                <span class="nav-desc">教师 / 管理员账号</span>
              </span>
            </button>

            <button
              v-if="canManageRbac"
              :class="['nav-item', 'nav-item-core', 'nav-item-admin', { active: tab === 'rbac' }]"
              type="button"
              @click="tab = 'rbac'"
            >
              <span class="nav-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4.5" y="10.5" width="15" height="9.5" rx="2"/><path d="M8 10.5V7.8a4 4 0 0 1 8 0v2.7"/><path d="M12 14.4v2.2"/></svg></span>
              <span class="nav-text">
                <span class="nav-title">权限组</span>
                <span class="nav-desc">模块 / 方法授权</span>
              </span>
            </button>

            <button
              v-if="isAdmin"
              :class="['nav-item', 'nav-item-core', 'nav-item-admin', { active: tab === 'dashboard' }]"
              type="button"
              @click="tab = 'dashboard'"
            >
              <span class="nav-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 20h16M7 17v-5m5 5V7m5 10v-8"/></svg></span>
              <span class="nav-text">
                <span class="nav-title">平台管理</span>
                <span class="nav-desc">用户与内容资源概览</span>
              </span>
            </button>

            <button
              v-if="isStudent && (!permissionsReady || hasPerm('school:view'))"
              :class="['nav-item', 'nav-item-core', { active: tab === 'schoolAnalytics' }]"
              type="button"
              @click="tab = 'schoolAnalytics'"
            >
              <span class="nav-ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M12 3.5 20 7v6c0 4.2-3.4 6.6-8 7.5-4.6-.9-8-3.3-8-7.5V7l8-3.5Z" />
                  <path d="M8.6 12.2l2.2 2.2 4.6-4.6" />
                </svg>
              </span>
              <span class="nav-text">
                <span class="nav-title">智能择校</span>
                <span class="nav-desc">冲稳保 / 对比 / 政策 / 热度</span>
              </span>
            </button>

            <button v-if="isStudent" :class="['nav-item', 'nav-item-core', { active: tab === 'assistant' }]" type="button" @click="tab = 'assistant'">
              <span class="nav-ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M21 12a8 8 0 0 1-8 8H7.5l-4 3v-4.6A8 8 0 0 1 13 4a8 8 0 0 1 8 8Z" />
                  <path d="M9 11h.01M13 11h.01M17 11h.01" />
                </svg>
              </span>
              <span class="nav-text">
                <span class="nav-title">AI 导学助手</span>
                <span class="nav-desc">引导答疑 / 陪伴学习</span>
              </span>
            </button>

            <button v-if="isStudent" :class="['nav-item', 'nav-item-core', { active: tab === 'practice' }]" type="button" @click="tab = 'practice'">
              <span class="nav-ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M4 20h4L18.5 9.5a2.1 2.1 0 0 0-3-3L5 17v3Z" />
                  <path d="M14 8l3 3" />
                </svg>
              </span>
              <span class="nav-text">
                <span class="nav-title">日常练习</span>
                <span class="nav-desc">刷题 / 错题本 / 学习统计</span>
              </span>
            </button>

            <button v-if="isStudent && (!permissionsReady || hasPerm('interview:view'))" :class="['nav-item', 'nav-item-core', { active: tab === 'interview' }]" type="button" @click="tab = 'interview'">
              <span class="nav-ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <rect x="9" y="3" width="6" height="11" rx="3" />
                  <path d="M5 11a7 7 0 0 0 14 0" />
                  <path d="M12 18v3M9 21h6" />
                </svg>
              </span>
              <span class="nav-text">
                <span class="nav-title">复试面试</span>
                <span class="nav-desc">多轮模拟 / AI 点评</span>
              </span>
            </button>

            <button v-if="!isAdmin && (!permissionsReady || hasPerm('mock:view'))" :class="['nav-item', 'nav-item-core', { active: tab === 'mock' }]" type="button" @click="tab = 'mock'">
              <span class="nav-ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M6 3.5h9l4.5 4.5V20a.5.5 0 0 1-.5.5H6a.5.5 0 0 1-.5-.5V4a.5.5 0 0 1 .5-.5Z" />
                  <path d="M14.5 3.7V8h4.3" />
                  <circle cx="11.5" cy="14.5" r="3.6" />
                  <path d="M11.5 12.6v2.1l1.4 1" />
                </svg>
              </span>
              <span class="nav-text">
                <span class="nav-title">独立模考</span>
                <span class="nav-desc">限时模考 / AI 批改 / 报告</span>
              </span>
            </button>
          </div>

          <div class="nav-group nav-group-sub">
            <span class="nav-divider" aria-hidden="true"></span>

            <button v-if="!permissionsReady || hasPerm('chat:view')" :class="['nav-item', 'nav-item-sub', { active: tab === 'chat' }]" type="button" @click="tab = 'chat'">
              <span class="nav-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11a7 7 0 0 1-7 7H8l-4 3v-5a7 7 0 1 1 16-5Z"/><path d="M8 11h8"/></svg></span>
              <span class="nav-title">
                实时消息
                <span v-if="chat.totalUnread" class="nav-badge">{{ chat.totalUnread > 99 ? '99+' : chat.totalUnread }}</span>
              </span>
              <span class="nav-desc">导师私聊 / 自习室</span>
            </button>
            <button v-if="!permissionsReady || hasPerm('policy:view')" :class="['nav-item', 'nav-item-sub', { active: tab === 'policy' }]" type="button" @click="tab = 'policy'">
              <span class="nav-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="3" width="14" height="18" rx="2"/><path d="M8 8h8M8 12h8M8 16h5"/></svg></span>
              <span class="nav-title">政策资讯</span>
              <span class="nav-desc">招生 / 考试 / 院校</span>
            </button>
            <button v-if="!permissionsReady || hasPerm('search:view')" :class="['nav-item', 'nav-item-sub', { active: tab === 'search' }]" type="button" @click="tab = 'search'">
              <span class="nav-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 4 4"/></svg></span>
              <span class="nav-title">全文搜索</span>
              <span class="nav-desc">联想 / 高亮 / 纠错 / 语义</span>
            </button>
          </div>
        </nav>

        <div v-if="overview" class="side-stats">
          <div>
            <b>{{ overview.streak ?? 0 }}</b>
            <span>连续天数</span>
          </div>
          <div>
            <b>{{ overview.rank || '—' }}</b>
            <span>今日排名</span>
          </div>
        </div>
      </aside>

      <main class="panel">
        <p v-if="message" class="message">{{ message }}</p>

        <!-- AI 导学助手（独立于实时聊天） -->
        <AssistantPage v-if="tab === 'assistant' && isStudent" />

        <!-- 日常练习与错题本 -->
        <PracticeView v-else-if="tab === 'practice' && isStudent" />

        <!-- 复试面试训练 -->
        <InterviewPanel v-else-if="tab === 'interview' && isStudent && hasPerm('interview:view')" :user="user" />

        <!-- 实时消息 -->
        <section v-else-if="tab === 'chat' && hasPerm('chat:view')">
          <ChatPanel :user="user" />
        </section>

        <!-- 学习计划 -->
        <section v-else-if="tab === 'plan' && !isAdmin && hasPerm('checkin:view')" class="plan-page">
          <p v-if="planSuccessMessage" class="message">{{ planSuccessMessage }}</p>
          <div class="page-head">
            <div class="page-head-main">
              <h1>学习计划</h1>
              <p class="page-desc">把大目标拆成每天能勾掉的小任务，完成率会自动统计。</p>
            </div>
            <button class="btn btn-primary" type="button" @click="openPlanModal">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true">
                <path d="M12 5v14M5 12h14" />
              </svg>
              新建计划
            </button>
          </div>

          <div class="stat-row">
            <div class="stat-card">
              <span class="stat-ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M12 3.5c3.6 3.2 5.5 6 5.5 9a5.5 5.5 0 0 1-11 0c0-3 1.9-5.8 5.5-9Z" />
                </svg>
              </span>
              <div class="stat-body">
                <p class="stat-label">连续学习</p>
                <p class="stat-value">{{ overview?.streak ?? 0 }}<em>天</em></p>
              </div>
            </div>
            <div class="stat-card">
              <span class="stat-ico" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <rect x="4" y="5" width="16" height="16" rx="3" />
                  <path d="M8 3v4M16 3v4M4 10h16" />
                </svg>
              </span>
              <div class="stat-body">
                <p class="stat-label">进行中计划</p>
                <p class="stat-value">{{ planStats.planCount }}<em>个</em></p>
              </div>
            </div>
            <div class="stat-card stat-card-rate">
              <span class="stat-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="8.5" /><path d="m8.5 12 2.3 2.3 4.7-4.7" /></svg></span>
              <div class="stat-body">
                <p class="stat-label">任务完成率</p>
                <p class="stat-value">{{ planStats.rate }}<em>%</em></p>
                <div class="mini-progress"><i :style="{ width: planStats.rate + '%' }"></i></div>
                <p class="stat-foot">{{ planStats.taskDone }} / {{ planStats.taskTotal }} 项已完成</p>
              </div>
            </div>
          </div>

          <div class="plan-layout">
            <div class="plan-main">
              <div class="plan-section-head"><div><h2>我的学习计划</h2><p>管理计划与任务，追踪学习进度</p></div><div class="plan-filters" aria-label="筛选计划"><button v-for="item in [{ key: 'all', label: '全部' }, { key: 'active', label: '进行中' }, { key: 'completed', label: '已完成' }]" :key="item.key" type="button" :class="{ active: planFilter === item.key }" :aria-pressed="planFilter === item.key" @click="planFilter = item.key">{{ item.label }}</button></div></div>
              <StateBlock v-if="planLoading" type="loading" title="正在加载学习计划…" />
              <div v-else-if="filteredPlans.length === 0" class="plan-empty"><svg viewBox="0 0 48 48" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="9" y="11" width="30" height="28" rx="5"/><path d="M16 8v6M32 8v6M9 19h30M16 27l3 3 5-5M27 27h6M27 33h6"/></svg><strong>{{ plans.length ? '没有符合条件的计划' : '暂无学习计划' }}</strong><p>{{ plans.length ? '试试切换其他状态' : '将备考目标拆分为可执行的学习任务。' }}</p></div>

              <article v-for="plan in filteredPlans" :key="plan.id" class="plan-card">
                <header class="plan-head">
                  <div class="plan-head-main">
                    <h3>{{ plan.planCycle }}</h3>
                    <p class="plan-time">
                      {{ formatDate(plan.startDate) }} ~ {{ formatDate(plan.endDate) }}
                      <span class="badge" :class="plan.planStatus === 'COMPLETED' ? 'badge-done' : 'badge-live'">
                        {{ plan.planStatus === 'COMPLETED' ? '已完成' : '进行中' }}
                      </span>
                    </p>
                  </div>
                  <div class="plan-actions">
                    <span class="plan-rate">{{ plan.completionRate || 0 }}%</span>
                    <button class="btn-icon-danger" type="button" title="删除计划" aria-label="删除计划" @click="removePlan(plan)">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M4 7h16M9.5 7V4.5h5V7M6.5 7l.8 12.2A1.8 1.8 0 0 0 9.1 21h5.8a1.8 1.8 0 0 0 1.8-1.8L17.5 7" />
                      </svg>
                    </button>
                  </div>
                </header>

                <div class="progress">
                  <div class="progress-bar" :style="{ width: (plan.completionRate || 0) + '%' }"></div>
                </div>
                <p class="plan-count">已完成 {{ plan.taskDone }} / {{ plan.taskTotal }} 项任务</p>

                <ul v-if="plan.tasks && plan.tasks.length" class="tasks">
                  <li v-for="task in plan.tasks" :key="task.id" :class="{ done: task.taskStatus === 'DONE' }">
                    <label class="check">
                      <input type="checkbox" :checked="task.taskStatus === 'DONE'" @change="toggleTask(task)" />
                      <span class="task-name">{{ task.taskName }}</span>
                    </label>
                    <span class="task-meta">{{ task.taskSubject }} · 截止 {{ formatDate(task.dueDate) }}</span>
                    <button class="btn-icon-ghost" type="button" title="删除任务" aria-label="删除任务" @click="removeTask(task)">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
                        <path d="M6 6l12 12M18 6L6 18" />
                      </svg>
                    </button>
                  </li>
                </ul>
                <p v-else class="tasks-empty">还没有任务，先在下面加一条。</p>

                <div class="add-task">
                  <input v-model="taskDrafts[plan.id].taskName" type="text" placeholder="新任务，如：高数第三章习题" />
                  <select v-model="taskDrafts[plan.id].taskSubject">
                    <option>政治</option>
                    <option>英语</option>
                    <option>数学</option>
                    <option>专业课</option>
                    <option>综合</option>
                  </select>
                  <input v-model="taskDrafts[plan.id].dueDate" type="date" />
                  <button class="btn btn-soft" type="button" @click="addTask(plan.id)">添加任务</button>
                </div>
              </article>
            </div>

            <aside class="plan-aside">
              <div class="calendar-card">
                <div class="calendar-head">
                  <strong>{{ calendarTitle }}</strong>
                  <div class="calendar-nav">
                    <button type="button" aria-label="上个月" title="上个月" @click="shiftMonth(-1)">‹</button>
                    <button type="button" aria-label="下个月" title="下个月" @click="shiftMonth(1)">›</button>
                  </div>
                </div>
                <div class="calendar-week">
                  <span v-for="weekday in ['日', '一', '二', '三', '四', '五', '六']" :key="weekday">{{ weekday }}</span>
                </div>
                <div class="calendar-grid">
                  <div
                    v-for="cell in calendarCells"
                    :key="cell.key"
                    :class="['calendar-cell', { blank: cell.blank, today: cell.isToday, 'has-task': cell.taskCount }]"
                    :title="cell.taskCount ? `${cell.taskCount} 项任务截止` : ''"
                  >
                    <template v-if="!cell.blank">
                      <span>{{ cell.day }}</span>
                      <i v-if="cell.taskCount" class="calendar-dot"></i>
                    </template>
                  </div>
                </div>
                <p class="calendar-legend"><i class="calendar-dot"></i> 有任务截止</p>
              </div>

              <div class="today-tasks"><div class="today-tasks-head"><strong>今日任务</strong><span>{{ todayTasks.length }} 项</span></div><ul v-if="todayTasks.length"><li v-for="task in todayTasks" :key="task.id"><span class="today-task-dot"></span><span>{{ task.taskName }}</span></li></ul><p v-else>今天暂无截止任务</p></div>
            </aside>
          </div>
        </section>

        <LearningCenter
          v-else-if="(tab === 'checkin' || tab === 'dashboard') && isStudent && hasPerm('checkin:view')"
          @navigate="tab = $event"
        />

        <!-- 智能择校：冲稳保推荐、院校对比、院校关注与埋点实时热度；政策订阅见政策资讯页 -->
        <section v-else-if="tab === 'schoolAnalytics' && hasPerm('school:view')" class="school-analytics-section">
          <SchoolAnalyticsPage :user-id="user ? user.id : null" :admin-mode="isAdmin" />
        </section>

        <!-- 政策资讯 -->
        <section v-else-if="tab === 'policy' && hasPerm('policy:view')">
          <div class="panel-head">
            <h2>政策资讯</h2>
            <span class="hint">研招网与院校官方信息汇总，可按类型、院校或地区订阅</span>
          </div>

          <div class="sub-card">
            <div class="sub-head">
              <h3>政策订阅</h3>
              <span class="hint">按政策类型、院校或地区订阅；订阅关系存 school_subscription</span>
            </div>
            <div class="sub-form">
              <select v-model="subForm.subscribeType">
                <option value="POLICY_TYPE">政策类型</option>
                <option value="SCHOOL">院校</option>
                <option value="REGION">地区</option>
              </select>
              <input v-model.trim="subForm.targetKey" type="text" placeholder="如 招生 / 四川大学 / 四川" />
              <button type="button" class="btn-primary" @click="doSubscribe">订阅</button>
            </div>
            <p v-if="subMessage" class="sub-message">{{ subMessage }}</p>
            <div class="sub-list">
              <div v-for="item in subscriptions" :key="item.id" class="sub-item">
                <div class="sub-item-main">
                  <span class="sub-type-tag">{{ typeLabel(item.subscribeType) }}</span>
                  <b>{{ item.targetKey }}</b>
                  <em v-if="item.noticeType">（{{ item.noticeType }}）</em>
                </div>
                <button type="button" class="btn-ghost" @click="doUnsubscribe(item.id)">取消</button>
              </div>
              <p v-if="!subscriptions.length" class="empty">还没有订阅，点击资讯卡片上的「订阅类型」可快速建立订阅</p>
            </div>
          </div>

          <form v-if="canPublishPolicy" class="create-plan publish-form" @submit.prevent="submitPolicy">
            <label>
              <span>标题</span>
              <input v-model="policyForm.title" type="text" placeholder="资讯标题" />
            </label>
            <label>
              <span>类型</span>
              <select v-model="policyForm.noticeType">
                <option>招生</option>
                <option>考试</option>
                <option>政策</option>
                <option>院校</option>
              </select>
            </label>
            <label>
              <span>来源</span>
              <input v-model="policyForm.noticeSource" type="text" />
            </label>
            <label>
              <span>生效日期</span>
              <input v-model="policyForm.effectTime" type="date" />
            </label>
            <label>
              <span>标签</span>
              <input v-model="policyForm.subTags" type="text" placeholder="多个用 | 分隔" />
            </label>
            <button type="submit" :disabled="publishing">{{ publishing ? '发布中…' : '发布资讯' }}</button>
          </form>
          <p v-if="canPublishPolicy" class="hint publish-hint">
            当前身份：{{ roleText(user.userRole) }}，可发布 / 编辑资讯；删除资讯仅管理员可操作。
          </p>

          <div class="chips">
            <button
              v-for="type in policyTypes"
              :key="type || 'all'"
              :class="['chip', { active: policyType === type }]"
              type="button"
              @click="switchPolicyType(type)"
            >
              {{ type || '全部' }}
            </button>
          </div>

          <p v-if="policyLoading" class="empty">加载中…</p>
          <p v-else-if="policies.length === 0" class="empty">暂无该类型的资讯</p>

          <article v-for="item in policies" :key="item.id" class="policy-card" @click="clickPolicy(item)">
            <div class="policy-top">
              <span class="type-tag">{{ item.noticeType }}</span>
              <span class="source">{{ item.noticeSource }}</span>
              <span class="date">{{ formatDate(item.effectTime) }}</span>
            </div>
            <h3>{{ item.title }}</h3>
            <p v-if="item.subTags" class="tags">
              <span v-for="tag in item.subTags.split('|')" :key="tag"># {{ tag }}</span>
            </p>
            <div class="policy-actions">
              <span v-if="isSubscribedType(item.noticeType)" class="sub-badge">已订阅该类型</span>
              <button type="button" class="btn-ghost" @click.stop="subscribeType(item.noticeType)">订阅类型</button>
            </div>
          </article>

          <nav v-if="!policyLoading && policyTotalPages > 1" class="policy-pager" aria-label="政策资讯分页">
            <button class="pager-button" type="button" :disabled="policyPage === 1" @click="changePolicyPage(policyPage - 1)">上一页</button>
            <div class="pager-numbers">
              <template v-for="item in policyPageItems" :key="item">
                <span v-if="typeof item === 'string'" class="pager-gap">···</span>
                <button
                  v-else
                  :class="['pager-number', { active: policyPage === item }]"
                  type="button"
                  :aria-current="policyPage === item ? 'page' : undefined"
                  @click="changePolicyPage(item)"
                >{{ item }}</button>
              </template>
            </div>
            <button class="pager-button" type="button" :disabled="policyPage === policyTotalPages" @click="changePolicyPage(policyPage + 1)">下一页</button>
          </nav>
        </section>

        <!-- 用户管理（需要 user:view 权限） -->
        <section v-else-if="tab === 'user' && canViewUsers">
          <div class="panel-head">
            <h2>用户管理</h2>
            <span class="hint">公开注册只能产生学生，教师 / 管理员由这里创建</span>
          </div>

          <form class="create-plan user-form" @submit.prevent="submitNewUser">
            <label>
              <span>账号</span>
              <input v-model="newUser.userName" type="text" placeholder="登录账号" />
            </label>
            <label>
              <span>初始密码</span>
              <input v-model="newUser.pwd" type="password" placeholder="至少 6 位" />
            </label>
            <label>
              <span>姓名</span>
              <input v-model="newUser.realName" type="text" placeholder="真实姓名" />
            </label>
            <label>
              <span>角色</span>
              <select v-model="newUser.userRole">
                <option value="TEACHER">教师</option>
                <option value="ADMIN">管理员</option>
                <option value="STUDENT">学生</option>
              </select>
            </label>
            <label>
              <span>手机号</span>
              <input v-model="newUser.phone" type="tel" maxlength="11" placeholder="选填" />
            </label>
            <label>
              <span>邮箱</span>
              <input v-model="newUser.email" type="email" placeholder="选填" />
            </label>
            <button type="submit" :disabled="creatingUser">{{ creatingUser ? '创建中…' : '创建账号' }}</button>
          </form>

          <div class="chips user-filter">
            <input v-model="userKeyword" class="search-input" type="text" placeholder="搜索账号 / 姓名 / 手机 / 邮箱" @keyup.enter="loadUsers" />
            <button class="chip" type="button" @click="loadUsers">搜索</button>
            <button :class="['chip', { active: userRoleFilter === '' }]" type="button" @click="switchUserRole('')">全部角色</button>
            <button :class="['chip', { active: userRoleFilter === 'STUDENT' }]" type="button" @click="switchUserRole('STUDENT')">学生</button>
            <button :class="['chip', { active: userRoleFilter === 'TEACHER' }]" type="button" @click="switchUserRole('TEACHER')">教师</button>
            <button :class="['chip', { active: userRoleFilter === 'ADMIN' }]" type="button" @click="switchUserRole('ADMIN')">管理员</button>
          </div>

          <p v-if="userLoading" class="empty">加载中…</p>
          <p v-else-if="users.length === 0" class="empty">没有符合条件的账号</p>

          <div v-else class="user-table">
            <div class="user-row user-head">
              <span>账号 / 姓名</span>
              <span>联系方式</span>
              <span>角色</span>
              <span>状态</span>
              <span>操作</span>
            </div>
            <div v-for="item in users" :key="item.id" class="user-row">
              <span>
                <b>{{ item.userName }}</b>
                <em>{{ item.realName || '未填写' }}</em>
              </span>
              <span class="contact">
                {{ item.phone || '未绑定手机' }}<br />
                {{ item.email || '未绑定邮箱' }}
              </span>
              <span>
                <select :value="item.userRole" @change="changeUserRole(item, $event)">
                  <option value="STUDENT">学生</option>
                  <option value="TEACHER">教师</option>
                  <option value="ADMIN">管理员</option>
                </select>
              </span>
              <span>
                <span :class="['status', item.userStatus === 'NORMAL' ? 'on' : 'off']">
                  {{ item.userStatus === 'NORMAL' ? '正常' : '已禁用' }}
                </span>
              </span>
              <span class="row-actions">
                <button class="link" type="button" @click="toggleUserStatus(item)">
                  {{ item.userStatus === 'NORMAL' ? '禁用' : '启用' }}
                </button>
                <button class="link danger" type="button" @click="removeUser(item)">删除</button>
              </span>
            </div>
          </div>

          <div class="pager">
            <button class="chip" type="button" :disabled="userPage <= 1" @click="turnUserPage(-1)">上一页</button>
            <span>第 {{ userPage }} 页 / 共 {{ userTotal }} 个账号</span>
            <button class="chip" type="button" :disabled="userPage * userPageSize >= userTotal" @click="turnUserPage(1)">下一页</button>
          </div>
        </section>

        <!-- 权限组管理（需要 rbac:manage 权限，模型模仿禅道） -->
        <section v-else-if="tab === 'rbac' && canManageRbac">
          <div class="panel-head">
            <h2>权限组（RBAC）</h2>
            <span class="hint">用户 → 权限组 → 模块 / 方法，与禅道一致</span>
          </div>

          <p v-if="!rbacLoaded" class="empty rbac-status" role="status">加载中…</p>
          <template v-else>
          <div class="chips">
            <button class="chip" type="button" @click="resetGroupForm">+ 新建权限组</button>
            <button
              v-for="group in rbacGroups"
              :key="group.id"
              :class="['chip', { active: editingGroup.id === group.id }]"
              type="button"
              @click="selectGroup(group)"
            >
              {{ group.name }}（{{ group.privileges.length }}）
            </button>
          </div>

          <form class="create-plan rbac-form" @submit.prevent="submitGroup">
            <label>
              <span>组名称</span>
              <input v-model="editingGroup.name" type="text" placeholder="如：教师组" />
            </label>
            <label>
              <span>说明</span>
              <input v-model="editingGroup.description" type="text" placeholder="这个组能做什么" />
            </label>
            <label>
              <span>状态</span>
              <select v-model="editingGroup.status">
                <option value="NORMAL">启用</option>
                <option value="DISABLED">禁用</option>
              </select>
            </label>
            <button type="submit">{{ editingGroup.id ? '保存修改' : '创建权限组' }}</button>
            <button v-if="editingGroup.id" class="link danger" type="button" @click="removeGroup(editingGroup)">
              删除该组
            </button>
          </form>

          <div class="rbac-grid">
            <div v-for="module in rbacCatalog" :key="module.module" class="rbac-module">
              <h4>{{ module.moduleLabel }} <span class="hint">{{ module.module }}</span></h4>
              <label v-for="method in module.methods" :key="method.method" class="check rbac-check">
                <input
                  type="checkbox"
                  :checked="editingGroup.privileges.includes(`${module.module}:${method.method}`)"
                  @change="togglePriv(`${module.module}:${method.method}`)"
                />
                <span>
                  {{ method.label }}
                  <em>{{ module.module }}:{{ method.method }}</em>
                </span>
              </label>
            </div>
          </div>

          <div class="panel-head rbac-assign-head">
            <h3>给用户分配权限组</h3>
            <span class="hint">填用户 ID → 读取 → 勾选 → 保存</span>
          </div>
          <div class="create-plan rbac-form">
            <label>
              <span>用户 ID</span>
              <input v-model="assignUserId" type="number" min="1" placeholder="如 2" />
            </label>
            <button class="ghost" type="button" @click="loadAssignGroups">读取当前分组</button>
          </div>
          <div class="chips">
            <label v-for="group in rbacGroups" :key="group.id" class="chip rbac-chip">
              <input v-model="assignGroupIds" type="checkbox" :value="group.id" />
              <span>{{ group.name }}</span>
            </label>
            <button class="chip" type="button" :disabled="assigning" @click="submitAssign">
              {{ assigning ? '保存中…' : '保存分组' }}
            </button>
          </div>
          </template>
        </section>

        <!-- 独立模考 -->
        <section v-else-if="tab === 'mock' && hasPerm('mock:view')">
          <MockExamHome :track-study="isStudent" :can-manage="hasPerm('mock:manage')" />
        </section>

        <!-- 平台管理：仅管理员可查看平台统计 -->
        <AdminPlatformPanel v-else-if="tab === 'dashboard' && isAdmin" />

        <!-- 全文搜索（成员 1：联想提示 / 关键词高亮 / 错别字纠错 / 语义搜索） -->
        <section v-else-if="tab === 'search' && hasPerm('search:view')">
          <SearchPage />
        </section>
      </main>
    </div>

    <!-- 新建学习计划：模态窗口 -->
    <Transition name="modal">
      <div v-if="planModalOpen" class="modal-mask" @click.self="closePlanModal">
        <div class="modal" role="dialog" aria-modal="true" aria-labelledby="plan-modal-title">
          <header class="modal-head">
            <div>
              <h2 id="plan-modal-title">新建学习计划</h2>
              <p>选一个周期和起止日期，之后可以随时往里加任务。</p>
            </div>
            <button class="modal-close" type="button" aria-label="关闭" title="关闭" @click="closePlanModal">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
                <path d="M6 6l12 12M18 6L6 18" />
              </svg>
            </button>
          </header>

          <form class="modal-body" @submit.prevent="submitPlan">
            <label class="field">
              <span>计划周期</span>
              <select v-model="newPlan.planCycle">
                <option value="本周">本周</option>
                <option value="本月">本月</option>
                <option value="百日冲刺">百日冲刺</option>
              </select>
            </label>
            <div class="field-row">
              <label class="field">
                <span>开始日期</span>
                <input v-model="newPlan.startDate" type="date" />
              </label>
              <label class="field">
                <span>结束日期</span>
                <input v-model="newPlan.endDate" type="date" />
              </label>
            </div>

            <footer class="modal-foot">
              <button class="btn btn-ghost" type="button" :disabled="saving" @click="closePlanModal">取消</button>
              <button class="btn btn-primary" type="submit" :disabled="saving">
                {{ saving ? '创建中…' : '创建计划' }}
              </button>
            </footer>
          </form>
          <p v-if="modalError" class="modal-error">{{ modalError }}</p>
        </div>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.home {
  min-height: 100vh;
  background: var(--color-surface-sub);
}
.topbar {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  padding: 0 var(--space-6);
  height: var(--topbar-h);
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: saturate(180%) blur(12px);
  border-bottom: 1px solid var(--color-line);
  position: sticky;
  top: 0;
  z-index: 30;
}
.collapse-btn {
  display: grid;
  place-items: center;
  flex: none;
  width: 32px;
  height: 32px;
  padding: 0;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-muted);
  cursor: pointer;
}
.collapse-btn svg {
  width: 18px;
  height: 18px;
}
.collapse-btn:hover {
  background: var(--color-surface-hover);
  color: var(--color-text);
}
.brand-mini {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  white-space: nowrap;
}
.brand-mark {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: var(--color-primary);
  color: #fff;
}
.brand-mark svg {
  width: 16px;
  height: 16px;
}
.brand-name {
  font-size: var(--text-base);
  font-weight: 650;
  letter-spacing: 0.2px;
  color: var(--color-text);
}
.crumb {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 0;
  padding-left: var(--space-4);
  border-left: 1px solid var(--color-line);
  font-size: var(--text-sm);
  color: var(--color-text-muted);
}
.crumb-root {
  white-space: nowrap;
}
.crumb strong {
  color: var(--color-text);
  font-weight: 600;
  white-space: nowrap;
}
.crumb-sep {
  color: var(--color-line-strong);
}
.topbar-right {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: var(--space-3);
}
.user-chip {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: 4px 10px 4px 4px;
  border-radius: var(--radius-pill);
  transition: background var(--dur) var(--ease);
}
.user-chip:hover {
  background: var(--color-surface-hover);
}
.user-avatar {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: var(--brand-100);
  color: var(--brand-700);
  font-size: var(--text-xs);
  font-weight: 600;
}
.user-meta {
  display: grid;
  line-height: 1.25;
}
.user-meta b {
  font-size: var(--text-sm);
  font-weight: 600;
  color: var(--color-text);
}
.user-meta em {
  font-style: normal;
  font-size: 11px;
  color: var(--color-text-faint);
}
.ghost {
  padding: 6px 12px;
  border: 1px solid var(--color-line-strong);
  border-radius: var(--radius-sm);
  background: var(--color-surface);
  color: var(--color-text-body);
  font-size: var(--text-sm);
  cursor: pointer;
}
.ghost:hover {
  border-color: var(--color-primary-line);
  background: var(--color-primary-soft);
  color: var(--color-primary-hover);
}

/* ============ 布局 ============ */
.layout {
  width: 100%;
  max-width: 1440px;
  margin: 0 auto;
  padding: var(--space-6) var(--space-6) var(--space-8);
  display: grid;
  grid-template-columns: var(--sidebar-w) minmax(0, 1fr);
  gap: var(--space-7);
  align-items: start;
  transition: grid-template-columns var(--dur) var(--ease);
}
.layout.is-collapsed {
  grid-template-columns: var(--sidebar-w-collapsed) minmax(0, 1fr);
  gap: var(--space-5);
}

/* ============ 侧栏：扁平、无卡片感 ============ */
.side {
  position: sticky;
  top: calc(var(--topbar-h) + var(--space-6));
  max-height: calc(100vh - var(--topbar-h) - var(--space-8));
  overflow-y: auto;
  padding-right: var(--space-3);
  border-right: 1px solid var(--color-line);
  background: transparent;
  height: fit-content;
}
.side-head {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: 0 var(--space-1) var(--space-4);
}
.avatar {
  display: grid;
  place-items: center;
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: var(--brand-100);
  color: var(--brand-700);
  font-size: var(--text-base);
  font-weight: 600;
}
.side-id {
  min-width: 0;
}
.eyebrow {
  margin: 0 0 1px;
  font-size: 11px;
  letter-spacing: 0.4px;
  color: var(--color-text-faint);
}
.hello {
  margin: 0;
  font-size: var(--text-sm);
  font-weight: 600;
  color: var(--color-text);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.sub {
  margin: 2px 0 0;
  font-size: 11px;
  color: var(--color-text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 学习计划：单独立项，扁平高亮，不用大卡片 */
.plan-entry {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-height: 44px;
  margin: 0 0 var(--space-3);
  padding: 0 10px;
  border: none;
  border-radius: var(--radius-md);
  background: var(--color-primary-soft);
  text-align: left;
  cursor: pointer;
  transition: background var(--dur) var(--ease), color var(--dur) var(--ease);
}
.plan-entry:hover {
  background: var(--brand-100);
}
.plan-entry-ico {
  display: grid;
  place-items: center;
  flex: none;
  width: 20px;
  height: 20px;
  color: var(--color-primary);
}
.plan-entry-ico svg {
  width: 20px;
  height: 20px;
}
.plan-entry-text {
  display: grid;
  gap: 1px;
  min-width: 0;
}
.plan-entry-title {
  font-size: var(--text-base);
  font-weight: 600;
  color: var(--brand-700);
}
.plan-entry-desc {
  font-size: 11px;
  color: var(--color-text-muted);
}
.plan-entry.active {
  background: var(--color-primary);
}
.plan-entry.active .plan-entry-ico {
  color: #fff;
}
.plan-entry.active .plan-entry-title {
  color: #fff;
}
.plan-entry.active .plan-entry-desc {
  color: rgba(255, 255, 255, 0.82);
}

/* 侧栏底部今日概览 */
.side-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: var(--space-2);
  margin-top: var(--space-4);
  padding-top: var(--space-3);
  border-top: 1px solid var(--color-line);
}
.side-stats > div {
  display: grid;
  gap: 1px;
  justify-items: center;
  padding: 6px 2px;
  border-radius: var(--radius-sm);
}
.side-stats b {
  font-size: var(--text-base);
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
.side-stats span {
  font-size: 11px;
  color: var(--color-text-faint);
}

/* ============ 导航 ============ */
.nav {
  display: grid;
  gap: var(--space-3);
  visibility: hidden;
}
.nav.ready {
  visibility: visible;
}
.nav-group {
  display: grid;
  gap: 2px;
}
.nav-divider {
  display: block;
  height: 1px;
  margin: var(--space-2) var(--space-1);
  background: var(--color-line);
}
.nav-group-label {
  display: none;
}
.nav-item {
  display: grid;
  gap: var(--space-1);
  min-height: var(--hit-min);
  padding: 8px 10px;
  border: none;
  border-radius: var(--radius-md);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background var(--dur) var(--ease), color var(--dur) var(--ease);
}

/* 核心功能：图标 + 标题 + 说明 */
.nav-item-core {
  grid-template-columns: 20px minmax(0, 1fr);
  align-items: center;
  gap: 12px;
  min-height: 44px;
}
.nav-ico {
  display: grid;
  place-items: center;
  width: 20px;
  height: 20px;
  color: var(--color-text-muted);
  transition: color var(--dur) var(--ease);
}
.nav-ico svg {
  width: 19px;
  height: 19px;
}
.nav-text {
  display: grid;
  gap: 0;
  min-width: 0;
}
.nav-item-core .nav-title {
  font-size: var(--text-base);
  font-weight: 550;
  color: var(--color-text-body);
}
.nav-item-core .nav-desc {
  font-size: 11px;
  line-height: 1.35;
  color: var(--color-text-faint);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.nav-item-core:hover {
  background: var(--color-surface-hover);
}
.nav-item-core:hover .nav-ico {
  color: var(--color-primary);
}
.nav-item-core.active {
  background: var(--color-primary-soft);
}
.nav-item-core.active .nav-ico {
  color: var(--color-primary);
}
.nav-item-core.active .nav-title {
  color: var(--brand-700);
  font-weight: 600;
}
.nav-item-core.active .nav-desc {
  color: var(--color-primary-hover);
  opacity: 0.75;
}

/* 次级入口：单行弱化 */
.nav-item-sub {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
  min-height: 36px;
  padding: 0 10px;
}
.nav-item-sub .nav-title {
  font-size: var(--text-sm);
  font-weight: 450;
  color: var(--color-text-muted);
}
.nav-item-sub .nav-desc {
  font-size: 11px;
  color: var(--color-text-faint);
  opacity: 0;
  transition: opacity var(--dur) var(--ease);
}
.nav-item-sub .nav-badge {
  margin-left: var(--space-1);
}
.nav-item-sub:hover {
  background: var(--color-surface-hover);
}
.nav-item-sub:hover .nav-title {
  color: var(--color-text-body);
}
.nav-item-sub:hover .nav-desc {
  opacity: 1;
}
.nav-item-sub.active {
  background: var(--color-primary-soft);
}
.nav-item-sub.active .nav-title {
  color: var(--brand-700);
  font-weight: 600;
}

.nav-item-admin .nav-title {
  font-weight: 600;
  color: var(--color-text-body);
}

.nav-item-admin .nav-ico {
  color: var(--brand-700);
}

.nav-title {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  font-size: var(--text-base);
  color: var(--color-text);
}
.nav-badge {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: var(--radius-pill);
  background: var(--color-danger);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
  text-align: center;
}
.nav-desc {
  font-size: var(--text-xs);
  color: var(--color-text-muted);
}

/* ============ 折叠态 ============ */
.side.collapsed {
  padding-right: var(--space-2);
}
.side.collapsed .side-id,
.side.collapsed .plan-entry-text,
.side.collapsed .nav-text,
.side.collapsed .nav-desc,
.side.collapsed .side-stats {
  display: none;
}
.side.collapsed .side-head {
  justify-content: center;
  padding: 0 0 var(--space-4);
}
.side.collapsed .plan-entry {
  justify-content: center;
  padding: 0;
  margin-bottom: var(--space-3);
}
.side.collapsed .nav-item-core {
  grid-template-columns: 1fr;
  justify-items: center;
  padding: 0;
}
.side.collapsed .nav-item-sub {
  justify-content: center;
  padding: 0;
  min-height: 40px;
}
.side.collapsed .nav-group-sub {
  display: none;
}
.panel {
  min-height: 560px;
  min-width: 0;
  padding-top: var(--space-1);
}
.message {
  margin: 0 0 var(--space-4);
  padding: 10px 14px;
  border-radius: var(--radius-md);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
  font-size: var(--text-sm);
  color: var(--brand-700);
}

/* ============ 按钮体系 ============ */
.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 36px;
  padding: 0 14px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  font-size: var(--text-sm);
  font-weight: 550;
  white-space: nowrap;
  cursor: pointer;
}
.btn svg {
  width: 16px;
  height: 16px;
}
.btn-primary {
  background: var(--color-primary);
  color: #fff;
  box-shadow: var(--shadow-xs);
}
.btn-primary:hover {
  background: var(--color-primary-hover);
  box-shadow: var(--shadow-sm);
}
.btn-primary:active {
  transform: translateY(1px);
}
.btn-soft {
  background: var(--brand-50);
  color: var(--brand-700);
}
.btn-soft:hover {
  background: var(--brand-100);
}
.btn-ghost {
  background: transparent;
  color: var(--color-text-body);
}
.btn-ghost:hover {
  background: var(--color-surface-hover);
}
.btn-block {
  width: 100%;
}

/* ============ 页面标题区 ============ */
.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--space-4);
  margin-bottom: var(--space-5);
}
.page-kicker {
  margin: 0 0 4px;
  font-size: var(--text-xs);
  letter-spacing: 0.4px;
  color: var(--color-text-faint);
}
.page-head h1 {
  margin: 0 0 4px;
  font-size: var(--text-2xl);
  font-weight: 650;
  letter-spacing: -0.3px;
  color: var(--color-text);
}
.page-desc {
  margin: 0;
  font-size: var(--text-sm);
  color: var(--color-text-muted);
}

/* ============ 统计卡 ============ */
.stat-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-3);
  margin-bottom: var(--space-5);
}
.stat-card {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-width: 0;
  padding: 14px 16px;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
  transition: border-color var(--dur) var(--ease), box-shadow var(--dur) var(--ease);
}
.stat-card:hover {
  border-color: var(--color-line-strong);
  box-shadow: var(--shadow-sm);
}
.stat-ico {
  display: grid;
  place-items: center;
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: var(--brand-50);
  color: var(--color-primary);
}
.stat-ico svg {
  width: 18px;
  height: 18px;
}
.stat-body {
  min-width: 0;
}
.stat-label {
  margin: 0 0 2px;
  font-size: var(--text-xs);
  color: var(--color-text-muted);
}
.stat-value {
  margin: 0;
  font-size: var(--text-xl);
  font-weight: 650;
  line-height: 1.2;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
.stat-value em {
  margin-left: 3px;
  font-style: normal;
  font-size: var(--text-xs);
  font-weight: 500;
  color: var(--color-text-faint);
}
.stat-card-rate {
  display: block;
}
.mini-progress {
  height: 5px;
  margin: 6px 0 4px;
  background: var(--brand-50);
  border-radius: 999px;
  overflow: hidden;
}
.mini-progress i {
  display: block;
  height: 100%;
  background: var(--color-primary);
  border-radius: 999px;
  transition: width var(--dur) var(--ease);
}
.stat-foot {
  margin: 0;
  font-size: 11px;
  color: var(--color-text-faint);
}

/* ============ 计划区布局 ============ */
.plan-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 276px;
  gap: var(--space-5);
  align-items: start;
}
.plan-main {
  display: grid;
  gap: var(--space-4);
  min-width: 0;
}
.plan-aside {
  position: sticky;
  top: calc(var(--topbar-h) + var(--space-6));
  display: grid;
  gap: var(--space-4);
}

.plan-card {
  padding: var(--space-5);
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
  transition: box-shadow var(--dur) var(--ease), border-color var(--dur) var(--ease);
}
.plan-card:hover {
  border-color: var(--color-line-strong);
  box-shadow: var(--shadow-sm);
}
.plan-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
}
.plan-head h3 {
  margin: 0 0 4px;
  font-size: var(--text-lg);
  font-weight: 600;
  color: var(--color-text);
}
.plan-time {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin: 0;
  font-size: var(--text-xs);
  color: var(--color-text-muted);
  font-variant-numeric: tabular-nums;
}
.badge {
  padding: 1px 8px;
  border-radius: var(--radius-pill);
  font-size: 11px;
  font-weight: 550;
}
.badge-live {
  background: var(--brand-50);
  color: var(--brand-700);
}
.badge-done {
  background: var(--color-success-soft);
  color: var(--color-success);
}
.plan-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}
.plan-rate {
  font-size: var(--text-xl);
  font-weight: 650;
  color: var(--color-primary);
  font-variant-numeric: tabular-nums;
}
.btn-icon-danger,
.btn-icon-ghost {
  display: grid;
  place-items: center;
  flex: none;
  width: 28px;
  height: 28px;
  padding: 0;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-faint);
  cursor: pointer;
}
.btn-icon-danger svg,
.btn-icon-ghost svg {
  width: 15px;
  height: 15px;
}
.btn-icon-danger:hover {
  background: var(--color-danger-soft);
  color: var(--color-danger);
}
.btn-icon-ghost:hover {
  background: var(--color-surface-hover);
  color: var(--color-text-body);
}
.progress {
  height: 6px;
  margin: var(--space-4) 0 6px;
  background: var(--color-surface-sub);
  border-radius: 999px;
  overflow: hidden;
}
.progress-bar {
  height: 100%;
  background: var(--color-primary);
  border-radius: 999px;
  transition: width var(--dur) var(--ease);
}
.plan-count {
  margin: 0 0 var(--space-3);
  font-size: var(--text-xs);
  color: var(--color-text-muted);
}
.tasks {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  gap: 6px;
}
.tasks li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border: 1px solid var(--color-line);
  border-radius: var(--radius-md);
  background: var(--color-surface-sub);
  font-size: var(--text-sm);
  transition: background var(--dur) var(--ease), border-color var(--dur) var(--ease);
}
.tasks li:hover {
  background: var(--color-surface-hover);
  border-color: var(--color-line-strong);
}
.tasks li.done {
  background: transparent;
  border-style: dashed;
}
.tasks li.done .task-name {
  text-decoration: line-through;
  color: var(--color-text-faint);
}
.check {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  cursor: pointer;
}
.check input {
  width: 15px;
  height: 15px;
  accent-color: var(--color-primary);
  cursor: pointer;
}
.task-name {
  color: var(--color-text-body);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.task-meta {
  margin-left: auto;
  font-size: 11px;
  color: var(--color-text-faint);
  white-space: nowrap;
}
.tasks-empty {
  margin: 0;
  padding: var(--space-4);
  border: 1px dashed var(--color-line-strong);
  border-radius: var(--radius-md);
  font-size: var(--text-sm);
  color: var(--color-text-muted);
  text-align: center;
}
.add-task {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: var(--space-3);
}
.add-task input,
.add-task select {
  padding: 7px 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: var(--radius-sm);
  background: var(--color-surface);
  font-size: var(--text-sm);
  color: var(--color-text);
  transition: border-color var(--dur) var(--ease), box-shadow var(--dur) var(--ease);
}
.add-task input:focus,
.add-task select:focus {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: var(--ring);
}
.add-task input[type='text'] {
  flex: 1;
  min-width: 180px;
}
.add-task .btn {
  height: 34px;
}

/* ============ 日历 ============ */
.calendar-card {
  padding: var(--space-4);
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
}
.calendar-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--space-3);
}
.calendar-head strong {
  font-size: var(--text-sm);
  font-weight: 600;
  color: var(--color-text);
}
.calendar-nav {
  display: flex;
  gap: 2px;
}
.calendar-nav button {
  width: 26px;
  height: 26px;
  padding: 0;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-muted);
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
}
.calendar-nav button:hover {
  background: var(--color-surface-hover);
  color: var(--color-text);
}
.calendar-week {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  margin-bottom: 4px;
}
.calendar-week span {
  text-align: center;
  font-size: 11px;
  color: var(--color-text-faint);
}
.calendar-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 2px;
}
.calendar-cell {
  position: relative;
  display: grid;
  place-items: center;
  height: 30px;
  border-radius: var(--radius-sm);
  font-size: var(--text-xs);
  color: var(--color-text-body);
  font-variant-numeric: tabular-nums;
}
.calendar-cell.blank {
  visibility: hidden;
}
.calendar-cell.today {
  background: var(--brand-50);
  color: var(--brand-700);
  font-weight: 650;
}
.calendar-cell.has-task {
  color: var(--color-text);
}
.calendar-dot {
  position: absolute;
  bottom: 3px;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--color-primary);
}
.calendar-legend {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: var(--space-3) 0 0;
  font-size: 11px;
  color: var(--color-text-faint);
}
.calendar-legend .calendar-dot {
  position: static;
}

/* 下一步提示卡 */
.focus-card {
  padding: var(--space-4);
  background: var(--brand-50);
  border-radius: var(--radius-lg);
}
.focus-title {
  margin: 0 0 6px;
  font-size: var(--text-sm);
  font-weight: 600;
  color: var(--brand-700);
}
.focus-text {
  margin: 0 0 var(--space-3);
  font-size: var(--text-xs);
  line-height: 1.6;
  color: var(--color-primary-hover);
  opacity: 0.85;
}

/* ============ 模态 ============ */
.modal-mask {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: grid;
  place-items: center;
  padding: var(--space-4);
  background: var(--color-overlay);
  backdrop-filter: blur(2px);
}
.modal {
  width: min(440px, 100%);
  background: var(--color-surface);
  border-radius: var(--radius-xl);
  box-shadow: var(--shadow-xl);
  overflow: hidden;
}
.modal-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-5) var(--space-5) 0;
}
.modal-head h2 {
  margin: 0 0 4px;
  font-size: var(--text-lg);
  font-weight: 650;
  color: var(--color-text);
}
.modal-head p {
  margin: 0;
  font-size: var(--text-xs);
  line-height: 1.6;
  color: var(--color-text-muted);
}
.modal-close {
  display: grid;
  place-items: center;
  flex: none;
  width: 28px;
  height: 28px;
  padding: 0;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-faint);
  cursor: pointer;
}
.modal-close svg {
  width: 15px;
  height: 15px;
}
.modal-close:hover {
  background: var(--color-surface-hover);
  color: var(--color-text);
}
.modal-body {
  display: grid;
  gap: var(--space-4);
  padding: var(--space-5);
}
.field {
  display: grid;
  gap: 6px;
}
.field > span {
  font-size: var(--text-xs);
  color: var(--color-text-muted);
}
.field input,
.field select {
  width: 100%;
  padding: 9px 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: var(--radius-sm);
  background: var(--color-surface);
  font-size: var(--text-sm);
  color: var(--color-text);
  transition: border-color var(--dur) var(--ease), box-shadow var(--dur) var(--ease);
}
.field input:focus,
.field select:focus {
  outline: none;
  border-color: var(--color-primary);
  box-shadow: var(--ring);
}
.field-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--space-3);
}
.modal-foot {
  display: flex;
  justify-content: flex-end;
  gap: var(--space-2);
  margin-top: var(--space-1);
}
.modal-error {
  margin: 0;
  padding: 0 var(--space-5) var(--space-5);
  font-size: var(--text-xs);
  color: var(--color-danger);
}
.modal-enter-active,
.modal-leave-active {
  transition: opacity var(--dur) var(--ease);
}
.modal-enter-active .modal,
.modal-leave-active .modal {
  transition: transform var(--dur) var(--ease), opacity var(--dur) var(--ease);
}
.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}
.modal-enter-from .modal,
.modal-leave-to .modal {
  opacity: 0;
  transform: translateY(8px) scale(0.985);
}

/* ============ 通用区块（打卡 / 政策 / 搜索等沿用） ============ */
.panel-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}
.panel-head h2 {
  margin: 0;
  font-size: var(--text-xl);
  font-weight: 650;
  letter-spacing: -0.2px;
  color: var(--color-text);
}
.hint {
  font-size: var(--text-xs);
  color: var(--color-text-muted);
}
.create-plan {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
  align-items: flex-end;
  padding: var(--space-4);
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: var(--radius-lg);
}
.create-plan label {
  display: grid;
  gap: var(--space-1);
  font-size: var(--text-xs);
  color: var(--color-text-muted);
}
.create-plan input,
.create-plan select {
  padding: 8px 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: var(--radius-sm);
  font-size: var(--text-sm);
  color: var(--color-text);
}
.create-plan button {
  padding: 9px 16px;
  border: none;
  border-radius: var(--radius-sm);
  background: var(--color-primary);
  color: var(--color-surface);
  font-size: var(--text-sm);
  font-weight: 550;
  cursor: pointer;
}
.create-plan button:hover {
  background: var(--color-primary-hover);
}
.create-plan button:disabled {
  opacity: 0.6;
}
.empty {
  margin: var(--space-3) 0 0;
  padding: var(--space-4);
  background: var(--color-surface);
  border: 1px dashed var(--color-line-strong);
  border-radius: var(--radius-md);
  font-size: var(--text-sm);
  color: var(--color-text-muted);
}
.chips {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}
.chip {
  padding: 6px 14px;
  border: 1px solid var(--color-line-strong);
  border-radius: 999px;
  background: var(--color-surface);
  color: var(--color-text-body);
  font-size: 12px;
  cursor: pointer;
}
.chip.active {
  border-color: var(--color-primary);
  background: var(--brand-50);
  color: var(--brand-700);
}
.policy-card {
  margin-bottom: 12px;
  padding: 16px 18px;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: 12px;
}
.policy-top {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.type-tag {
  padding: 1px 8px;
  border-radius: 999px;
  background: var(--brand-50);
  color: var(--brand-700);
}
.date {
  margin-left: auto;
}
.policy-card h3 {
  margin: 8px 0 6px;
  font-size: 15px;
  color: var(--color-text);
  line-height: 1.5;
}
.policy-actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
}
.sub-badge {
  font-size: 12px;
  color: #067647;
  background: #edf7ed;
  border-radius: 6px;
  padding: 2px 8px;
}
.sub-card {
  margin: 16px 0;
  padding: 16px 18px;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: 12px;
}
.sub-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
.sub-head h3 {
  margin: 0;
  font-size: 15px;
  color: var(--color-text);
}
.sub-form {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.sub-form select,
.sub-form input {
  height: 34px;
  border: 1px solid var(--color-line-strong);
  border-radius: 8px;
  padding: 0 10px;
  font-size: 13px;
  background: var(--color-surface);
  color: var(--color-text-body);
}
.sub-form input {
  min-width: 200px;
  flex: 1;
}
.sub-message {
  margin: 10px 0 0;
  font-size: 12px;
  color: #067647;
}
.sub-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 12px;
}
.sub-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  border: 1px solid var(--color-line);
  border-radius: 10px;
  padding: 10px 12px;
  font-size: 13px;
}
.sub-item-main {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.sub-type-tag {
  color: var(--brand-700);
  background: var(--brand-50);
  border-radius: 6px;
  padding: 1px 8px;
  font-size: 12px;
}
.sub-item em {
  font-style: normal;
  color: var(--color-text-muted);
}
.policy-pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin: 20px 0 4px;
}
.pager-numbers {
  display: flex;
  align-items: center;
  gap: 6px;
}
.pager-button,
.pager-number {
  min-width: 34px;
  height: 34px;
  padding: 0 10px;
  border: 1px solid var(--color-line-strong);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-text-body);
  font-size: 12px;
  cursor: pointer;
}
.pager-button:hover:not(:disabled),
.pager-number:hover:not(.active) {
  border-color: var(--color-primary-line);
  color: var(--brand-700);
}
.pager-number.active {
  border-color: var(--color-primary);
  background: var(--color-primary);
  color: var(--color-surface);
  font-weight: 600;
}
.pager-button:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}
.pager-gap {
  min-width: 20px;
  color: var(--color-text-faint);
  text-align: center;
}
.tags {
  margin: 0;
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--color-primary);
}
.publish-form {
  margin-bottom: 12px;
}
.publish-form label:first-child input {
  min-width: 220px;
}
.publish-hint {
  display: block;
  margin-bottom: 14px;
}

.user-form {
  margin-bottom: 6px;
}
.user-filter {
  margin: 16px 0;
  align-items: center;
}
.search-input {
  padding: 7px 12px;
  border: 1px solid var(--color-line-strong);
  border-radius: 999px;
  font-size: 12px;
  min-width: 220px;
}
.user-table {
  margin-top: 6px;
  background: var(--color-surface);
  border: 1px solid var(--color-line);
  border-radius: 12px;
  overflow: hidden;
}
.user-row {
  display: grid;
  grid-template-columns: 1.4fr 1.6fr 110px 80px 120px;
  gap: 12px;
  align-items: center;
  padding: 12px 16px;
  border-top: 1px solid var(--color-surface-sub);
  font-size: 13px;
  color: var(--color-text);
}
.user-row:first-child {
  border-top: none;
}
.user-head {
  background: var(--color-surface-sub);
  font-size: 12px;
  color: var(--color-text-muted);
}
.user-row b {
  display: block;
  font-weight: 600;
}
.user-row em {
  font-style: normal;
  font-size: 12px;
  color: var(--color-text-muted);
}
.user-row .contact {
  font-size: 12px;
  line-height: 1.7;
  color: var(--color-text-muted);
}
.user-row select {
  padding: 6px 8px;
  border: 1px solid var(--color-line-strong);
  border-radius: 7px;
  font-size: 12px;
  background: var(--color-surface);
}
.status {
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11px;
}
.status.on {
  background: var(--color-success-soft);
  color: var(--color-success);
}
.status.off {
  background: var(--color-danger-soft);
  color: var(--color-danger);
}
.row-actions {
  display: flex;
  gap: 12px;
}
.pager {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 14px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.pager .chip:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.rbac-form {
  margin-bottom: 14px;
}
.rbac-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 12px;
  margin: 12px 0 20px;
}
.rbac-module {
  padding: 12px 14px;
  border: 1px solid var(--color-line);
  border-radius: 10px;
  background: var(--color-surface-sub);
}
.rbac-module h4 {
  margin: 0 0 8px;
  font-size: 14px;
  color: var(--color-text);
}
.rbac-check {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
  font-size: 13px;
  color: var(--color-text-body);
}
.rbac-check em {
  margin-left: 6px;
  font-style: normal;
  font-size: 11px;
  color: var(--color-text-faint);
}
.rbac-assign-head {
  margin-top: 8px;
}
.rbac-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
/* ============ 响应式 ============ */
@media (max-width: 1240px) {
  .layout {
    max-width: none;
    padding: var(--space-5) var(--space-5) var(--space-8);
    gap: var(--space-5);
  }
  .plan-layout {
    grid-template-columns: minmax(0, 1fr) 244px;
  }
}

@media (max-width: 1080px) {
  .stat-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .plan-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .plan-aside {
    position: static;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    align-items: start;
  }
}

@media (max-width: 860px) {
  .layout,
  .layout.is-collapsed {
    grid-template-columns: 1fr;
    gap: var(--space-4);
    padding: var(--space-4) var(--space-4) var(--space-7);
  }
  .side {
    position: static;
    max-height: none;
    overflow: visible;
    padding-right: 0;
    padding-bottom: var(--space-3);
    border-right: none;
    border-bottom: 1px solid var(--color-line);
  }
  .side.collapsed .side-id,
  .side.collapsed .plan-entry-text,
  .side.collapsed .nav-text,
  .side.collapsed .nav-desc,
  .side.collapsed .side-stats {
    display: revert;
  }
  .side.collapsed .nav-item-sub .nav-title {
    display: flex;
  }
  .side.collapsed .nav-group-sub {
    display: grid;
  }
  .side.collapsed .nav-item-sub::after,
  .collapse-btn {
    display: none;
  }
  .nav-group {
    grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  }
  .side-stats {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .user-row {
    grid-template-columns: 1fr;
    gap: 6px;
  }
  .user-head {
    display: none;
  }
  .page-head {
    flex-direction: column;
    align-items: stretch;
    gap: var(--space-3);
  }
  .page-head .btn {
    align-self: flex-start;
  }
  .plan-aside {
    grid-template-columns: minmax(0, 1fr);
  }
  .crumb,
  .brand-name {
    display: none;
  }
}

@media (max-width: 560px) {
  .stat-row {
    grid-template-columns: minmax(0, 1fr);
  }
  .plan-card {
    padding: var(--space-4);
  }
  .task-meta {
    display: none;
  }
  .field-row {
    grid-template-columns: minmax(0, 1fr);
  }
  .topbar {
    padding: 0 var(--space-3);
    gap: var(--space-2);
  }
  .user-meta {
    display: none;
  }
}
/* 学习工作台：紧凑的信息层级 */
.side { max-height: none; overflow: visible; }
.side-head { padding-bottom: 12px; }
.side-head .sub, .nav-desc, .plan-entry-desc { display: none; }
.plan-entry { min-height: 38px; margin-bottom: 4px; background: transparent; }
.plan-entry-ico, .plan-entry-title { color: var(--color-text-muted); }
.plan-entry.active { background: var(--color-primary-soft); }
.plan-entry.active .plan-entry-ico, .plan-entry.active .plan-entry-title { color: var(--color-primary); }
.nav { gap: 4px; }
.nav-item-core, .nav-item-sub { min-height: 38px; padding: 6px 10px; }
.nav-item-sub { justify-content: flex-start; gap: 12px; }
.nav-item-sub.active .nav-ico { color: var(--color-primary); }
.nav-divider { margin: 6px 4px; }
.side-stats { margin-top: 10px; padding-top: 8px; }
.plan-page { --color-text: #1e293b; --color-text-muted: #64748b; }
.plan-page .page-head { align-items: center; margin-bottom: 18px; }
.plan-page .page-head h1 { font-size: 24px; }
.plan-page .btn, .plan-page input, .plan-page select { border-radius: 8px; }
.plan-page .stat-row { margin-bottom: 20px; }
.plan-page .stat-row { grid-template-columns: repeat(3, minmax(0, 1fr)); }
.side-stats { grid-template-columns: repeat(2, 1fr); }
@media (max-width: 760px) { .plan-page .stat-row { grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); } }
.plan-page .stat-card { padding: 12px 14px; min-height: 78px; box-shadow: var(--shadow-xs); }
.plan-page .stat-card-rate { display: flex; }
.plan-page .stat-card-rate .stat-body { flex: 1; }
.plan-page .stat-card:nth-child(2) .stat-ico { color: #b7791f; background: #fff7e7; }
.plan-page .stat-card:nth-child(3) .stat-ico { color: #0f766e; background: #eaf8f5; }
.plan-page .stat-card:nth-child(4) .stat-ico { color: #7c3aed; background: #f3efff; }
.plan-page .mini-progress { margin: 5px 0 3px; height: 4px; background: #eeecfa; }
.plan-page .plan-layout { grid-template-columns: minmax(0, 1fr) 248px; gap: 16px; }
.plan-section-head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 12px; }
.plan-section-head h2 { margin: 0; font-size: 16px; color: var(--color-text); }
.plan-section-head p { margin: 4px 0 0; font-size: 12px; color: var(--color-text-muted); }
.plan-filters { display: flex; gap: 3px; padding: 3px; background: #eef1f7; border-radius: 9px; }
.plan-filters button { padding: 6px 10px; border: 0; border-radius: 7px; background: transparent; color: var(--color-text-muted); font-size: 12px; cursor: pointer; transition: background var(--dur), color var(--dur); }
.plan-filters button.active { background: white; color: var(--color-primary); box-shadow: var(--shadow-xs); font-weight: 600; }
.plan-empty { min-height: 210px; display: flex; flex-direction: column; align-items: center; justify-content: center; padding: 24px; background: white; border: 1px solid var(--color-line); border-radius: var(--radius-lg); box-shadow: var(--shadow-xs); text-align: center; }
.plan-empty svg { width: 48px; height: 48px; margin-bottom: 12px; color: #a5b4fc; }
.plan-empty strong { font-size: 14px; color: var(--color-text); }
.plan-empty p { margin: 6px 0 0; font-size: 12px; color: var(--color-text-muted); }
.plan-page .tasks li.done { order: 1; opacity: .68; border-style: solid; }
.plan-page .calendar-card, .today-tasks { padding: 16px; border: 1px solid var(--color-line); border-radius: var(--radius-lg); background: white; box-shadow: var(--shadow-xs); }
.plan-page .calendar-cell.today { color: white; background: var(--color-primary); }
.plan-page .calendar-cell.today .calendar-dot { background: white; }
.today-tasks-head { display: flex; align-items: center; justify-content: space-between; color: var(--color-text); font-size: 13px; }
.today-tasks-head span { color: var(--color-text-muted); font-size: 11px; }
.today-tasks p { margin: 14px 0 2px; color: var(--color-text-muted); font-size: 12px; }
.today-tasks ul { display: grid; gap: 10px; margin: 12px 0 0; padding: 0; list-style: none; font-size: 12px; color: var(--color-text); }
.today-tasks li { display: flex; align-items: flex-start; gap: 8px; overflow-wrap: anywhere; }
.today-task-dot { width: 6px; height: 6px; flex: none; margin-top: 5px; border-radius: 50%; background: var(--color-primary); }
@media (max-width: 1080px) { .plan-page .plan-layout { grid-template-columns: minmax(0, 1fr); } .plan-page .plan-aside { position: static; grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 600px) { .plan-page .plan-aside { grid-template-columns: 1fr; } .plan-section-head { align-items: flex-start; } }
</style>
