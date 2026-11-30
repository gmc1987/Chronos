<script setup>
import { reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import StudentServiceOption from '../components/StudentServiceOption.vue'
import { issueStudentService, loadStudentServices, reviewStudentService, studentDestinationSummary, submitStudentService } from '../api/studentOperations'

const schoolId = ref('')
const kind = ref('CERTIFICATE')
const tabs = { CERTIFICATE: '职业考证', TEXTBOOK: '教材需求与发放', DESTINATION: '毕业去向' }
const statuses = { SUBMITTED: '待复核', APPROVED: '已通过', REJECTED: '已驳回', ISSUED: '已发放' }
const destinations = { EMPLOYMENT: '就业', FURTHER_STUDY: '升学', ENTREPRENEURSHIP: '创业', SEEKING: '待就业', OTHER: '其他' }
const filters = reactive({ page: 1, size: 10, keyword: '', status: '', termId: '' })
const rows = ref([])
const summary = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const createDialog = ref(false)
const issuance = ref(null)
const draft = ref({})
const issue = ref({})
let request = 0
async function load() {
  const version = ++request
  if (!schoolId.value) { rows.value = []; summary.value = []; total.value = 0; loading.value = false; return }
  loading.value = true
  try {
    const params = { ...filters, schoolId: schoolId.value, kind: kind.value, page: filters.page - 1 }
    const [records, counts] = await Promise.all([loadStudentServices(params),
      kind.value === 'DESTINATION' && params.termId
        ? studentDestinationSummary({ schoolId: params.schoolId, termId: params.termId }) : null])
    if (version !== request) return
    rows.value = records.data.content
    total.value = records.data.totalElements
    summary.value = counts?.data || []
  } finally { if (version === request) loading.value = false }
}
function search() { filters.page = 1; return load() }
function create() {
  draft.value = { schoolId: schoolId.value, kind: kind.value, title: '', termId: filters.termId, studentId: '',
    classId: '', courseId: '', employerId: '', quantity: 1, destinationType: '' }
  createDialog.value = true
}
async function submit() {
  saving.value = true
  try {
    await submitStudentService(draft.value)
    createDialog.value = false
    ElMessage.success('已登记，等待独立复核')
    await search()
  } finally { saving.value = false }
}
async function review(row, approved) {
  let note = ''
  try {
    if (!approved) note = (await ElMessageBox.prompt('填写驳回原因', '驳回复核', {
      inputType: 'textarea', inputValidator: text => Boolean(text?.trim() && text.length <= 1000) || '请输入 1 至 1000 字'
    })).value
    else await ElMessageBox.confirm('确认该条登记信息准确？', '通过复核', { confirmButtonText: '确认通过' })
  } catch { return }
  await reviewStudentService(row.id, { approved, note })
  ElMessage.success(approved ? '复核已通过' : '记录已驳回')
  await load()
}
function openIssue(row) {
  issuance.value = row
  issue.value = { certificateNo: '', quantity: row.quantity - (row.issued_quantity || 0) }
}
async function deliver() {
  saving.value = true
  try {
    await issueStudentService(issuance.value.id, issue.value)
    issuance.value = null
    ElMessage.success('发放已登记')
    await load()
  } finally { saving.value = false }
}
watch(schoolId, () => { filters.termId = ''; filters.keyword = ''; filters.status = ''; createDialog.value = false; issuance.value = null; search() })
watch(kind, () => { filters.keyword = ''; filters.status = ''; search() })
</script>

<template>
  <section class="page">
    <h2>学生发展服务</h2>
    <OrganizationSelect v-model="schoolId" school-only placeholder="选择所属学校" class="org" />
    <el-tabs v-model="kind"><el-tab-pane v-for="(label,key) in tabs" :key="key" :name="key" :label="label" /></el-tabs>
    <template v-if="schoolId">
      <div class="toolbar">
        <div class="field"><StudentServiceOption v-model="filters.termId" :school-id="schoolId" type="term" placeholder="全部学期" @change="search" /></div>
        <el-select v-model="filters.status" clearable placeholder="全部状态">
          <el-option v-for="(label,key) in statuses" :key="key" :value="key" :label="label" />
        </el-select>
        <el-input v-model="filters.keyword" placeholder="搜索学生、课程、班级或登记名称" clearable @keyup.enter="search" />
        <el-button @click="search">查询</el-button>
        <el-button v-permission="['education:student-services:manage']" type="primary" @click="create">
          {{ { CERTIFICATE:'登记考证报名',TEXTBOOK:'登记教材需求',DESTINATION:'登记毕业去向' }[kind] }}
        </el-button>
      </div>
      <el-descriptions v-if="kind === 'DESTINATION' && filters.termId" title="已复核去向统计" border :column="5">
        <el-descriptions-item v-for="(label,key) in destinations" :key="key" :label="label">
          {{ summary.find(item => item.destination_type === key)?.total || 0 }}
        </el-descriptions-item>
      </el-descriptions>
      <el-table v-loading="loading" :data="rows" border>
        <el-table-column prop="term_name" label="学期" min-width="138" />
        <el-table-column prop="title" :label="kind === 'CERTIFICATE' ? '报考项目' : kind === 'TEXTBOOK' ? '教材名称' : '去向说明'" min-width="150" />
        <el-table-column v-if="kind !== 'TEXTBOOK'" prop="student_name" label="学生" min-width="105" />
        <el-table-column prop="class_name" label="班级" min-width="150" />
        <template v-if="kind === 'TEXTBOOK'">
          <el-table-column prop="course_name" label="课程" min-width="135" />
          <el-table-column prop="quantity" label="需求数" width="85" />
          <el-table-column prop="issued_quantity" label="实发数" width="85" />
        </template>
        <el-table-column v-if="kind === 'CERTIFICATE'" prop="certificate_no" label="证书编号" min-width="130" />
        <template v-if="kind === 'DESTINATION'">
          <el-table-column label="去向类型" width="105"><template #default="{row}">{{ destinations[row.destination_type] }}</template></el-table-column>
          <el-table-column prop="employer_name" label="关联企业" min-width="145" />
        </template>
        <el-table-column label="状态" width="110"><template #default="{row}">{{ row.status === 'APPROVED' && row.issued_quantity ? '部分发放' : statuses[row.status] }}</template></el-table-column>
        <el-table-column prop="review_note" label="复核意见" min-width="130" show-overflow-tooltip />
        <AdaptiveActionColumn label="操作" width="160"><template #default="{row}">
          <span v-if="row.status === 'SUBMITTED'" v-permission="['education:student-services:review']">
            <el-button link type="success" @click="review(row,true)">通过</el-button><el-button link type="danger" @click="review(row,false)">驳回</el-button>
          </span>
          <el-button v-if="row.status === 'APPROVED' && kind !== 'DESTINATION'" v-permission="['education:student-services:manage']" link type="primary" @click="openIssue(row)">{{ kind === 'CERTIFICATE' ? '登记证书' : '登记发放' }}</el-button>
        </template></AdaptiveActionColumn>
      </el-table>
      <el-pagination v-model:current-page="filters.page" v-model:page-size="filters.size" :page-sizes="[10,20,50]" :total="total"
        layout="total, sizes, prev, pager, next" @current-change="load" @size-change="search" />
    </template>
    <el-dialog v-model="createDialog" :title="tabs[draft.kind]" width="600px">
      <el-form label-width="110px">
        <el-form-item label="学期"><StudentServiceOption v-model="draft.termId" :school-id="schoolId" type="term" placeholder="选择登记学期" @change="draft.classId = ''; draft.courseId = ''" /></el-form-item>
        <el-form-item :label="draft.kind === 'CERTIFICATE' ? '报考项目' : draft.kind === 'TEXTBOOK' ? '教材名称' : '去向说明'"><el-input v-model="draft.title" maxlength="150" /></el-form-item>
        <template v-if="draft.kind === 'TEXTBOOK'">
          <el-form-item label="行政班"><StudentServiceOption v-model="draft.classId" :school-id="schoolId" :term-id="draft.termId" :disabled="!draft.termId" type="class" placeholder="选择开课计划中的班级" @change="draft.courseId = ''" /></el-form-item>
          <el-form-item label="课程"><StudentServiceOption v-model="draft.courseId" :school-id="schoolId" :term-id="draft.termId" :class-id="draft.classId" :disabled="!draft.classId" type="course" placeholder="选择该班开设课程" /></el-form-item>
          <el-form-item label="需求数量"><el-input-number v-model="draft.quantity" :min="1" :max="100000" /></el-form-item>
        </template>
        <el-form-item v-else label="学生"><StudentServiceOption v-model="draft.studentId" :school-id="schoolId" :type="draft.kind === 'DESTINATION' ? 'graduate' : 'student'" placeholder="输入姓名或学号查询" /></el-form-item>
        <template v-if="draft.kind === 'DESTINATION'">
          <el-form-item label="去向类型">
            <el-select v-model="draft.destinationType" @change="draft.employerId = ''"><el-option v-for="(label,key) in destinations" :key="key" :label="label" :value="key" /></el-select>
          </el-form-item>
          <el-form-item v-if="draft.destinationType === 'EMPLOYMENT'" label="实习企业档案"><StudentServiceOption v-model="draft.employerId" :school-id="schoolId" type="employer" placeholder="可选，仅本校已审核企业" /></el-form-item>
        </template>
      </el-form>
      <template #footer><el-button type="primary" :loading="saving" :disabled="!draft.termId || !draft.title?.trim()" @click="submit">提交登记</el-button></template>
    </el-dialog>
    <el-dialog :model-value="!!issuance" :title="issuance?.kind === 'CERTIFICATE' ? '登记证书' : '登记发放'" width="500px" @update:model-value="open => { if (!open) issuance = null }">
      <el-form v-if="issuance" label-width="105px">
        <el-form-item v-if="issuance.kind === 'CERTIFICATE'" label="证书编号"><el-input v-model="issue.certificateNo" maxlength="80" /></el-form-item>
        <el-form-item v-else label="本次发放数"><el-input-number v-model="issue.quantity" :min="1" :max="issuance.quantity - (issuance.issued_quantity || 0)" /></el-form-item>
      </el-form>
      <template #footer><el-button type="primary" :loading="saving" @click="deliver">确认发放</el-button></template>
    </el-dialog>
  </section>
</template>

<style scoped>
.page { padding: 24px; }
.org { max-width: 300px; margin-bottom: 14px; }
.toolbar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 14px; }
.toolbar .field, .toolbar .el-input, .toolbar .el-select { width: 240px; }
.el-descriptions { margin-bottom: 14px; }
.el-pagination { justify-content: flex-end; margin-top: 12px; }
</style>
