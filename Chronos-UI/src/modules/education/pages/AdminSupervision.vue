<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  archiveSupervisionPlan, assignSupervisionPatrol, completeSupervisionPlan, createSupervisionIssue,
  createSupervisionObservation, createSupervisionPlan, exportSupervisionPatrolReport,
  pageSupervisionIssues, pageSupervisionPatrolLessons, pageSupervisionPatrolReport, pageSupervisionPlans,
  pageSupervisionRecords, publishSupervisionPlan, reviewSupervisionIssue, startSupervisionPlan,
  supervisionAssignmentSupervisors, supervisionObservationTeachers, supervisionPatrolTerms, supervisionRectification
} from '../../../api/admin'
import { getDeliveryContext, hasAdminPermission } from '../../../store/auth'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import SupervisionTeacherSetup from '../components/SupervisionTeacherSetup.vue'

const customer = getDeliveryContext().mode === 'customer'
const canManage = hasAdminPermission('education:supervision:plan:create')
const canAssign = hasAdminPermission('education:supervision:assignment:create')
const canRegisterIssue = hasAdminPermission('education:supervision:issue:create')
const canReview = hasAdminPermission('education:supervision:review:create')
const teachers = ref([])
const supervisors = ref([])
const organizationSelect = ref(null)
const schoolId = ref('')
const schoolOptions = computed(() => organizationSelect.value?.options || [])
const schoolName = id => schoolOptions.value.find(option => option.id === id)?.organizationName
  || (id === 'ALL' ? '历史未指定机构' : '—')
const assignmentLoading = ref(false)
let listVersion = 0
let scheduleVersion = 0
const observation = ref({ course: '', location: '', startsAt: '', endsAt: '' })

const plans = ref([])
const schedules = ref([])
const scheduleTotal = ref(0)
const schedulePage = ref(1)
const lessonLoading = ref(false)
const selectedLesson = ref(null)
const assignmentPlan = ref(null)
const terms = ref([])
const patrolMode = ref('schedule')
const reportTerm = ref('')
const recordsTerm = ref('')
const summaryRows = ref([])
const reportLoading = ref(false)
const exporting = ref(false)
let reportRequest = 0
let termRequest = 0
const filters = reactive(Object.fromEntries(['plans', 'records', 'issues', 'summary'].map(key =>
  [key, { page: 1, size: 10, total: 0, keyword: '', status: '' }]
)))
const planStatuses = { DRAFT: '草稿', PUBLISHED: '已发布', IN_PROGRESS: '进行中', COMPLETED: '已完成', ARCHIVED: '已归档' }
const issueStatuses = { OPEN: '待整改', RECTIFYING: '退回整改', REVIEWING: '待复查', CLOSED: '已关闭' }
const dateStatuses = { SCHEDULED: '正常', MOVED_IN: '调课', MAKEUP: '补课', SUBSTITUTED: '代课' }
const records = ref([])
const issues = ref([])
const loading = ref(false)
const dialog = ref(false)
const assignmentDialog = ref(false)
const issueDialog = ref(false)
const reviewDialog = ref(false)
const draft = ref({ schoolId: '', name: '', startDate: '', endDate: '' })
const assignment = ref({})
const issue = ref({ recordId: '', severity: 'NORMAL', title: '', description: '', ownerId: '', dueAt: '' })
const review = ref({ issueId: '', approved: true, comment: '', content: '' })
const savingAssignment = ref(false)
const unwrap = response => response?.data?.content || response?.data || []
const contextFor = key => ({
  schoolId: schoolId.value, keyword: filters[key].keyword.trim(), status: filters[key].status,
  page: filters[key].page - 1, size: filters[key].size
})
const readSnapshot = row => {
  try { return JSON.parse(row.scheduleContextSnapshotJson || '{}') }
  catch { return {} }
}
const dateTimeLabel = value => typeof value === 'string' ? value.replace('T', ' ') : ''
const currentSchool = () => schoolId.value

async function load() {
  const selected = currentSchool()
  const version = ++listVersion
  if (!selected) return
  loading.value = true
  try {
    const entries = await Promise.all([
      pageSupervisionPlans(contextFor('plans')),
      canRegisterIssue || canReview ? pageSupervisionRecords({
        ...contextFor('records'), semesterCode: recordsTerm.value
      }) : null,
      canReview ? pageSupervisionIssues({ ...contextFor('issues'), semesterCode: recordsTerm.value }) : null
    ])
    if (version !== listVersion) return
    ;[[plans, 'plans'], [records, 'records'], [issues, 'issues']].forEach(([target, key], index) => {
      target.value = unwrap(entries[index])
      filters[key].total = entries[index]?.data?.totalElements || 0
    })
  } catch (cause) { if (version === listVersion) ElMessage.error(cause?.message || '督导记录加载失败') }
  finally { if (version === listVersion) loading.value = false }
}
function search(key) {
  filters[key].page = 1
  return key === 'summary' ? loadReport() : load()
}
async function loadReport() {
  const version = ++reportRequest
  const params = { ...contextFor('summary'), semesterCode: reportTerm.value }
  if (!params.schoolId || !params.semesterCode) {
    summaryRows.value = []
    filters.summary.total = 0
    reportLoading.value = false
    return
  }
  reportLoading.value = true
  try {
    const result = await pageSupervisionPatrolReport(params)
    if (version !== reportRequest) return
    summaryRows.value = unwrap(result)
    filters.summary.total = result?.data?.totalElements || 0
  } catch (cause) { if (version === reportRequest) ElMessage.error(cause?.message || '统计加载失败') }
  finally { if (version === reportRequest) reportLoading.value = false }
}
async function exportReport() {
  exporting.value = true
  try {
    const file = await exportSupervisionPatrolReport({ schoolId: schoolId.value, semesterCode: reportTerm.value,
      keyword: filters.summary.keyword.trim() })
    const url = URL.createObjectURL(file)
    const link = document.createElement('a')
    link.href = url
    link.download = '教务巡堂统计.xlsx'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (cause) { ElMessage.error(cause?.message || '导出失败') }
  finally { exporting.value = false }
}
function openPlan() {
  draft.value = { schoolId: schoolId.value, name: '', startDate: '', endDate: '' }
  dialog.value = true
}

async function save() {
  if (!draft.value.schoolId) return ElMessage.warning('请选择督导计划所属机构')
  try {
    await createSupervisionPlan(draft.value)
    dialog.value = false
    ElMessage.success('督导计划已保存')
    if (schoolId.value === draft.value.schoolId) await load()
    else schoolId.value = draft.value.schoolId
  } catch (cause) { ElMessage.error(cause?.message || '督导计划保存失败') }
}
async function transition(row) {
  try {
    if (row.status === 'DRAFT') await publishSupervisionPlan(row.id)
    else if (row.status === 'PUBLISHED') await startSupervisionPlan(row.id)
    else if (row.status === 'IN_PROGRESS') await completeSupervisionPlan(row.id)
    else if (row.status === 'COMPLETED') await archiveSupervisionPlan(row.id)
    ElMessage.success('计划状态已更新')
    await load()
  } catch (cause) { ElMessage.error(cause?.message || '状态更新失败') }
}
async function openAssignment(row) {
  ++scheduleVersion
  assignmentPlan.value = row
  assignment.value = { planId: row.id, schoolId: row.schoolId, supervisorId: '', teacherId: '',
    semesterCode: terms.value.find(term => term.current)?.code || terms.value[0]?.code || '', date: '', keyword: '' }
  selectedLesson.value = null
  schedules.value = []
  scheduleTotal.value = 0
  schedulePage.value = 1
  supervisors.value = []
  teachers.value = []
  patrolMode.value = customer && !terms.value.length ? 'manual' : 'schedule'
  observation.value = { course: '', location: '', startsAt: '', endsAt: '' }
  assignmentDialog.value = true
  assignmentLoading.value = true
  try {
    const [accounts, options] = await Promise.all([
      supervisionAssignmentSupervisors(row.id),
      customer ? supervisionObservationTeachers(row.id) : null
    ])
    if (assignment.value.planId !== row.id) return
    supervisors.value = unwrap(accounts)
    teachers.value = unwrap(options)
  } catch (cause) { ElMessage.error(cause?.message || '本校督导分派选项加载失败') }
  finally { if (assignment.value.planId === row.id) assignmentLoading.value = false }
}
function disabledPatrolDate(date) {
  const plan = assignmentPlan.value
  const term = terms.value.find(item => item.code === assignment.value.semesterCode)
  if (!term || !plan) return true
  const day = [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'),
    String(date.getDate()).padStart(2, '0')].join('-')
  return day < plan.startDate || day > plan.endDate || day < term.startDate || day > term.endDate
}
function searchLessons() {
  schedulePage.value = 1
  return loadLessons()
}
async function loadLessons() {
  const version = ++scheduleVersion
  selectedLesson.value = null
  schedules.value = []
  scheduleTotal.value = 0
  const value = assignment.value
  if (!value.semesterCode || !value.date) {
    lessonLoading.value = false
    return
  }
  lessonLoading.value = true
  try {
    const result = await pageSupervisionPatrolLessons(value.planId, {
      semesterCode: value.semesterCode, date: value.date, keyword: value.keyword.trim(),
      page: schedulePage.value - 1, size: 10
    })
    if (version !== scheduleVersion) return
    schedules.value = unwrap(result)
    scheduleTotal.value = result?.data?.totalElements || 0
  } catch (cause) { if (version === scheduleVersion) ElMessage.error(cause?.message || '日期课表加载失败') }
  finally { if (version === scheduleVersion) lessonLoading.value = false }
}
async function saveAssignment() {
  const value = assignment.value
  if (savingAssignment.value || !value.supervisorId) return
  savingAssignment.value = true
  try {
    const base = { planId: value.planId, supervisorId: value.supervisorId }
    if (patrolMode.value === 'manual') {
      await createSupervisionObservation({ ...base, teacherId: value.teacherId, ...observation.value })
    } else {
      const lesson = selectedLesson.value
      if (!lesson) return ElMessage.warning('请选择日期课次')
      await assignSupervisionPatrol({ ...base, semesterCode: value.semesterCode, date: value.date,
        occurrenceKey: lesson.key, revision: lesson.revision })
    }
    assignmentDialog.value = false
    ElMessage.success('督导任务已分配')
    await loadReport()
  } catch (cause) { ElMessage.error(cause?.message || '任务分配失败') }
  finally { savingAssignment.value = false }
}
function openIssue(row) {
  issue.value = { recordId: row.id, severity: 'NORMAL', title: '', description: '', ownerId: '', dueAt: '',
    patrolTeacher: readSnapshot(row).sourceEntryId ? readSnapshot(row).teacherName : '' }
  issueDialog.value = true
}
async function saveIssue() {
  if (!issue.value.title.trim() || (!issue.value.patrolTeacher && !issue.value.ownerId.trim())) {
    ElMessage.warning('请填写问题标题和整改负责人登录账号')
    return
  }
  try {
    await createSupervisionIssue(issue.value.recordId, {
      severity: issue.value.severity,
      title: issue.value.title.trim(),
      description: issue.value.description,
      ownerId: issue.value.patrolTeacher ? null : issue.value.ownerId.trim(),
      dueAt: issue.value.dueAt || null
    })
    issueDialog.value = false
    ElMessage.success('督导问题已登记')
    await load()
  } catch (cause) { ElMessage.error(cause?.message || '登记问题失败') }
}
async function openReview(row) {
  try {
    const response = await supervisionRectification(row.id)
    review.value = { issueId: row.id, approved: true, comment: '', content: response?.data || '' }
    reviewDialog.value = true
  } catch (cause) { ElMessage.error(cause?.message || '整改内容加载失败') }
}
async function saveReview() {
  try {
    await reviewSupervisionIssue(review.value.issueId, {
      approved: review.value.approved,
      comment: review.value.comment
    })
    reviewDialog.value = false
    ElMessage.success(review.value.approved ? '整改复查已通过' : '整改已退回')
    await load()
  } catch (cause) { ElMessage.error(cause?.message || '复查失败') }
}
watch(schoolId, async selected => {
  const version = ++termRequest
  assignmentDialog.value = false
  ++scheduleVersion
  plans.value = []
  records.value = []
  issues.value = []
  terms.value = []
  recordsTerm.value = ''
  reportTerm.value = ''
  Object.values(filters).forEach(item => { item.page = 1; item.total = 0 })
  load()
  loadReport()
  if (!selected) return
  try {
    const response = await supervisionPatrolTerms(selected)
    if (version !== termRequest) return
    terms.value = unwrap(response)
    reportTerm.value = terms.value.find(term => term.current)?.code || terms.value[0]?.code || ''
    loadReport()
  } catch (cause) { if (version === termRequest) ElMessage.error(cause?.message || '学期加载失败') }
})
</script>

<template>
  <section class="page">
    <header><div><h1>督导中心</h1><p>管理督导计划、评价记录与整改复查。</p></div><div><el-button @click="load">刷新</el-button><SupervisionTeacherSetup v-if="customer && canManage" /><el-button v-if="canManage" type="primary" @click="openPlan">新建计划</el-button></div></header>
    <OrganizationSelect ref="organizationSelect" v-model="schoolId" school-only
      placeholder="按所属机构查询" style="width: 280px; margin-bottom: 12px" />
    <div v-if="schoolId" class="filters">
      <el-input v-model="filters.plans.keyword" clearable placeholder="计划名称" @keyup.enter="search('plans')" />
      <el-select v-model="filters.plans.status" clearable placeholder="计划状态">
        <el-option v-for="(label, value) in planStatuses" :key="value" :label="label" :value="value" />
      </el-select>
      <el-button @click="search('plans')">查询计划</el-button>
    </div>
    <el-table v-loading="loading" :data="plans" border>
      <el-table-column prop="name" label="计划名称" min-width="220" />
      <el-table-column label="所属机构" min-width="160">
        <template #default="{ row }">{{ schoolName(row.schoolId) }}</template>
      </el-table-column>
      <el-table-column prop="startDate" label="开始日期" />
      <el-table-column prop="endDate" label="结束日期" />
      <el-table-column label="状态"><template #default="{ row }">{{ planStatuses[row.status] || row.status }}</template></el-table-column>
      <AdaptiveActionColumn v-if="canManage || canAssign" label="操作" width="180"><template #default="{ row }">
        <el-button v-if="canManage && ['DRAFT', 'PUBLISHED', 'IN_PROGRESS', 'COMPLETED'].includes(row.status)" link type="primary" @click="transition(row)">{{ { DRAFT: '发布', PUBLISHED: '开始', IN_PROGRESS: '完成', COMPLETED: '归档' }[row.status] }}</el-button>
        <el-button v-if="canAssign && ['PUBLISHED', 'IN_PROGRESS'].includes(row.status) && row.schoolId && row.schoolId !== 'ALL'" link type="primary" @click="openAssignment(row)">分配任务</el-button>
      </template></AdaptiveActionColumn>
    </el-table>
    <el-empty v-if="!schoolId" description="请选择所属机构" />
    <template v-else>
    <el-pagination v-model:current-page="filters.plans.page" v-model:page-size="filters.plans.size"
      :page-sizes="[10, 20, 50]" :total="filters.plans.total" layout="total, sizes, prev, pager, next"
      @current-change="load" @size-change="search('plans')" />
    <template v-if="canRegisterIssue || canReview">
    <h2>督导评价</h2>
    <div class="filters">
      <el-select v-model="recordsTerm" clearable placeholder="全部学期">
        <el-option v-for="term in terms" :key="term.code" :label="term.name" :value="term.code" />
      </el-select>
      <el-input v-model="filters.records.keyword" clearable placeholder="课程、部门或督导账号" @keyup.enter="search('records')" />
      <el-button @click="filters.issues.page = 1; search('records')">查询评价</el-button>
    </div>
    <el-table :data="records" border>
      <el-table-column prop="submittedAt" label="提交时间" width="180" />
      <el-table-column prop="supervisorId" label="督导账号" min-width="160" />
      <el-table-column label="授课教师" min-width="155">
        <template #default="{ row }">{{ readSnapshot(row).teacherName || row.teacherId }}</template>
      </el-table-column>
      <el-table-column label="实际课次" min-width="235">
        <template #default="{ row }">
          {{ readSnapshot(row).course || readSnapshot(row).courseName || '—' }}
          {{ dateTimeLabel(readSnapshot(row).startsAt) }}
        </template>
      </el-table-column>
      <AdaptiveActionColumn v-if="canRegisterIssue" label="操作" width="120"><template #default="{ row }"><el-button link type="primary" @click="openIssue(row)">登记问题</el-button></template></AdaptiveActionColumn>
    </el-table>
    <el-pagination v-model:current-page="filters.records.page" v-model:page-size="filters.records.size"
      :page-sizes="[10, 20, 50]" :total="filters.records.total" layout="total, sizes, prev, pager, next"
      @current-change="load" @size-change="search('records')" />
    </template>
    <template v-if="canReview">
    <h2>整改与复查</h2>
    <div class="filters">
      <el-input v-model="filters.issues.keyword" clearable placeholder="问题标题、部门或整改账号" @keyup.enter="search('issues')" />
      <el-select v-model="filters.issues.status" clearable placeholder="整改状态">
        <el-option v-for="(label, value) in issueStatuses" :key="value" :label="label" :value="value" />
      </el-select>
      <el-button @click="search('issues')">查询整改</el-button>
    </div>
    <el-table :data="issues" border>
      <el-table-column prop="title" label="问题" min-width="220" />
      <el-table-column prop="ownerId" label="整改负责人" min-width="160" />
      <el-table-column label="状态" width="120"><template #default="{ row }">{{ issueStatuses[row.status] }}</template></el-table-column>
      <el-table-column prop="dueAt" label="截止时间" width="180" />
      <AdaptiveActionColumn label="操作" width="120"><template #default="{ row }"><el-button v-if="row.status === 'REVIEWING'" link type="primary" @click="openReview(row)">复查</el-button></template></AdaptiveActionColumn>
    </el-table>
    <el-pagination v-model:current-page="filters.issues.page" v-model:page-size="filters.issues.size"
      :page-sizes="[10, 20, 50]" :total="filters.issues.total" layout="total, sizes, prev, pager, next"
      @current-change="load" @size-change="search('issues')" />
    </template>
    <h2>巡堂统计</h2>
    <div class="filters">
      <el-select v-model="reportTerm" placeholder="统计学期" @change="search('summary')">
        <el-option v-for="term in terms" :key="term.code" :label="term.name" :value="term.code" />
      </el-select>
      <el-input v-model="filters.summary.keyword" clearable placeholder="归属部门" @keyup.enter="search('summary')" />
      <el-button :disabled="!reportTerm" @click="search('summary')">查询统计</el-button>
      <el-button type="primary" :disabled="!reportTerm" :loading="exporting" @click="exportReport">导出巡堂记录</el-button>
    </div>
    <el-table v-loading="reportLoading" :data="summaryRows" border>
      <el-table-column prop="department" label="授课教师归属部门" min-width="180" />
      <el-table-column prop="assigned" label="已分派" />
      <el-table-column prop="completed" label="已完成" />
      <el-table-column prop="evaluated" label="已评价" />
      <el-table-column prop="issues" label="问题数" />
      <el-table-column prop="closed" label="已关闭" />
    </el-table>
    <el-pagination v-model:current-page="filters.summary.page" v-model:page-size="filters.summary.size"
      :page-sizes="[10, 20, 50]" :total="filters.summary.total" layout="total, sizes, prev, pager, next"
      @current-change="loadReport" @size-change="search('summary')" />
    </template>
    <el-dialog v-model="dialog" title="新建督导计划" width="520px"><el-form label-width="90px"><el-form-item label="所属机构" required>
      <el-select v-model="draft.schoolId" filterable placeholder="选择督导计划所属机构" style="width: 100%">
        <el-option v-for="option in schoolOptions" :key="option.id" :label="option.organizationName" :value="option.id" />
      </el-select>
    </el-form-item><el-form-item label="名称"><el-input v-model="draft.name" maxlength="200" /></el-form-item><el-form-item label="开始日期"><el-date-picker v-model="draft.startDate" type="date" value-format="YYYY-MM-DD" /></el-form-item><el-form-item label="结束日期"><el-date-picker v-model="draft.endDate" type="date" value-format="YYYY-MM-DD" /></el-form-item></el-form><template #footer><el-button @click="dialog = false">取消</el-button><el-button type="primary" @click="save">保存</el-button></template></el-dialog>
    <el-dialog v-model="assignmentDialog" title="分配督导任务" width="min(1020px, 95vw)">
      <el-form label-width="110px">
        <el-form-item label="所属机构"><el-input :model-value="schoolName(assignment.schoolId)" disabled /></el-form-item>
        <el-form-item label="督导登录账号" required>
          <el-select v-model="assignment.supervisorId" filterable :loading="assignmentLoading"
            placeholder="选择本校督导账号" no-data-text="本校暂无有督导权限且已绑定教师档案的账号">
            <el-option v-for="account in supervisors" :key="account.username" :value="account.username"
              :label="`${account.name}（${account.username}）`" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="customer" label="课次来源">
          <el-radio-group v-model="patrolMode">
            <el-radio-button value="schedule">日期课表</el-radio-button>
            <el-radio-button value="manual" :disabled="assignmentPlan?.status !== 'PUBLISHED'">独立课次</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <template v-if="patrolMode === 'manual'">
          <el-form-item label="授课教师">
            <el-select v-model="assignment.teacherId" filterable placeholder="选择本校教师">
              <el-option v-for="option in teachers" :key="option.id" :value="option.id" :label="option.name" />
            </el-select>
          </el-form-item>
          <el-form-item label="课程名称"><el-input v-model="observation.course" maxlength="150" /></el-form-item>
          <el-form-item label="上课地点"><el-input v-model="observation.location" maxlength="150" /></el-form-item>
          <el-form-item label="课次开始"><el-date-picker v-model="observation.startsAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
          <el-form-item label="课次结束"><el-date-picker v-model="observation.endsAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
        </template>
        <template v-else>
          <el-form-item label="学期" required>
            <el-select v-model="assignment.semesterCode" placeholder="选择学期" @change="assignment.date = ''; searchLessons()">
              <el-option v-for="term in terms" :key="term.code" :label="term.name" :value="term.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="巡堂日期" required>
            <el-date-picker v-model="assignment.date" type="date" value-format="YYYY-MM-DD"
              placeholder="选择巡堂日期" :disabled-date="disabledPatrolDate"
              :default-value="assignmentPlan?.startDate ? new Date(assignmentPlan.startDate + 'T00:00:00') : undefined"
              @change="searchLessons" />
          </el-form-item>
          <el-form-item label="课次查询">
            <div class="filters">
              <el-input v-model="assignment.keyword" clearable placeholder="课程、班级、教师或教室" @keyup.enter.prevent="searchLessons" />
              <el-button :disabled="!assignment.date" @click="searchLessons">查询课次</el-button>
            </div>
          </el-form-item>
        </template>
      </el-form>
      <template v-if="patrolMode === 'schedule'">
        <el-table v-loading="lessonLoading" :data="schedules" row-key="key" highlight-current-row
          border @current-change="selectedLesson = $event" :empty-text="assignment.date ? '当日无可分配课次' : '请选择巡堂日期'">
          <el-table-column prop="course" label="课程" min-width="150" />
          <el-table-column prop="teachingClass" label="教学班" min-width="150" />
          <el-table-column prop="teacherName" label="实际授课教师" min-width="110" />
          <el-table-column prop="location" label="实际教室" min-width="110" />
          <el-table-column label="时间" width="132">
            <template #default="{ row }">{{ row.startsAt.slice(11, 16) }}–{{ row.endsAt.slice(11, 16) }}</template>
          </el-table-column>
          <el-table-column label="生效安排" width="95">
            <template #default="{ row }">{{ dateStatuses[row.status] || row.status }}</template>
          </el-table-column>
        </el-table>
        <el-pagination v-model:current-page="schedulePage" :page-size="10" :total="scheduleTotal"
          layout="total, prev, pager, next" @current-change="loadLessons" />
      </template>
      <template #footer>
        <el-button @click="assignmentDialog = false">取消</el-button>
        <el-button type="primary" :loading="savingAssignment"
          :disabled="assignmentLoading || !assignment.supervisorId || (patrolMode === 'schedule' && !selectedLesson)"
          @click="saveAssignment">确认分配</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="issueDialog" title="登记督导问题" width="600px">
      <el-form label-width="110px">
        <el-form-item label="严重程度"><el-select v-model="issue.severity"><el-option label="一般" value="NORMAL" /><el-option label="严重" value="CRITICAL" /></el-select></el-form-item>
        <el-form-item label="问题标题"><el-input v-model="issue.title" maxlength="200" /></el-form-item>
        <el-form-item label="问题描述"><el-input v-model="issue.description" type="textarea" :rows="3" /></el-form-item>
        <el-form-item label="整改负责人"><el-input v-if="issue.patrolTeacher" :model-value="issue.patrolTeacher" disabled />
          <el-input v-else v-model="issue.ownerId" placeholder="输入授课教师登录账号" /></el-form-item>
        <el-form-item label="截止时间"><el-date-picker v-model="issue.dueAt" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="issueDialog = false">取消</el-button><el-button type="primary" @click="saveIssue">登记</el-button></template>
    </el-dialog>
    <el-dialog v-model="reviewDialog" title="整改复查" width="520px">
      <el-form label-width="100px">
        <el-form-item label="整改内容"><div class="rectification">{{ review.content || '—' }}</div></el-form-item>
        <el-form-item label="复查结论"><el-radio-group v-model="review.approved"><el-radio :value="true">通过</el-radio><el-radio :value="false">退回整改</el-radio></el-radio-group></el-form-item>
        <el-form-item label="复查意见"><el-input v-model="review.comment" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="reviewDialog = false">取消</el-button><el-button type="primary" @click="saveReview">提交复查</el-button></template>
    </el-dialog>
  </section>
</template>

<style scoped>
.filters { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.filters :is(.el-input, .el-select) { width: 220px; }
.el-pagination { margin: 10px 0 18px; }
.rectification { white-space: pre-wrap; overflow-wrap: anywhere; }
.page { padding: 24px; } header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 18px; } h1 { margin: 0 0 6px; } h2 { margin: 24px 0 12px; font-size: 18px; } p { color: #84909a; }</style>
