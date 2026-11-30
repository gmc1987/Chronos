<script setup>
import { reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { clearanceDepartments, clearanceItems, clearanceRules, completeClearance, loadClearance,
  saveClearanceRule, verifyClearanceItem } from '../api/studentOperations'

const props = defineProps({ schoolId: String })
const rows = ref([])
const items = ref([])
const rules = ref([])
const departments = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const query = reactive({ keyword: '', status: '', page: 1, size: 10 })
const selected = ref(null)
const detail = ref(false)
const configuration = ref(false)
const draft = ref(null)
const labels = { OPEN: '办理中', COMPLETE: '已办结', PENDING: '待核查', BLOCKED: '未通过', PASSED: '已通过' }
const kinds = { DORM: '退宿自动核查', INTERNSHIP: '实习结项自动核查', MANUAL: '责任部门人工核查' }
let sequence = 0
async function load() {
  const version = ++sequence
  if (!props.schoolId) { rows.value = []; total.value = 0; loading.value = false; return }
  loading.value = true
  try {
    const { data } = await loadClearance({ ...query, schoolId: props.schoolId, page: query.page - 1 })
    if (version !== sequence) return
    rows.value = data.content
    total.value = data.totalElements
    if (selected.value) selected.value = data.content.find(item => item.id === selected.value.id) || selected.value
  } finally { if (version === sequence) loading.value = false }
}
function search() { query.page = 1; return load() }
async function open(row) {
  selected.value = row
  items.value = (await clearanceItems(row.id)).data
  detail.value = true
}
async function verify(row, passed) {
  let evidence = ''
  if (row.verify_kind === 'MANUAL') {
    try {
      evidence = (await ElMessageBox.prompt('填写责任部门的核查依据', '人工核查', {
        inputType: 'textarea', confirmButtonText: '确定', cancelButtonText: '取消',
        inputValidator: text => Boolean(text?.trim() && text.length <= 1000) || '请输入 1 至 1000 字'
      })).value
    } catch { return }
  }
  const { data } = await verifyClearanceItem(selected.value.id, row.id, { passed, evidence })
  ElMessage[data === 'PASSED' ? 'success' : 'warning'](data === 'PASSED' ? '核查通过' : '核查未通过')
  await open(selected.value)
  await load()
}
async function finish() {
  const { data } = await completeClearance(selected.value.id)
  ElMessage[data ? 'success' : 'warning'](data ? '离校已办结' : '仍有核查项未通过')
  await open(data ? { ...selected.value, status: 'COMPLETE' } : selected.value)
  await load()
}
async function openRules() {
  const [ruleData, departmentData] = await Promise.all([clearanceRules(props.schoolId), clearanceDepartments(props.schoolId)])
  rules.value = ruleData.data
  departments.value = departmentData.data
  draft.value = null
  configuration.value = true
}
function editRule(row) {
  draft.value = row ? { code: row.code, label: row.label, kind: row.verify_kind, departmentId: row.department_id, active: row.active }
    : { code: '', label: '', kind: 'MANUAL', departmentId: '', active: true }
}
async function save() {
  saving.value = true
  try {
    await saveClearanceRule(props.schoolId, draft.value)
    ElMessage.success('核查项配置已保存')
    await openRules()
  } finally { saving.value = false }
}
watch(() => props.schoolId, () => { detail.value = false; configuration.value = false; selected.value = null; search() }, { immediate: true })
defineExpose({ search })
</script>

<template>
  <section v-if="schoolId" class="clearance">
    <h3>毕业离校</h3>
    <div class="toolbar">
      <el-input v-model="query.keyword" clearable placeholder="学生姓名或学号" @keyup.enter="search" />
      <el-select v-model="query.status" clearable placeholder="离校状态"><el-option label="办理中" value="OPEN" /><el-option label="已办结" value="COMPLETE" /></el-select>
      <el-button @click="search">查询离校记录</el-button>
      <el-button v-permission="['education:graduation-audit:manage']" @click="openRules">配置离校核查项</el-button>
    </div>
    <el-table :data="rows" v-loading="loading" border>
      <el-table-column prop="student_name" label="学生" min-width="135" />
      <el-table-column prop="student_no" label="学号" min-width="125" />
      <el-table-column label="毕业资格" width="110"><template #default="{row}">{{ row.qualification_status === 'APPROVED' ? '已批准' : '未批准' }}</template></el-table-column>
      <el-table-column label="学籍状态" width="110"><template #default="{row}">{{ row.enrollment_status === 'GRADUATED' ? '已毕业' : row.enrollment_status }}</template></el-table-column>
      <el-table-column label="离校状态" width="115"><template #default="{row}">{{ labels[row.status] }}</template></el-table-column>
      <el-table-column label="核查进度" width="100"><template #default="{row}">{{ row.passed_items }} / {{ row.total_items }}</template></el-table-column>
      <AdaptiveActionColumn label="操作"><template #default="{row}"><el-button link type="primary" @click="open(row)">查看核查项</el-button></template></AdaptiveActionColumn>
    </el-table>
    <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :total="total" :page-sizes="[10,20,50]"
      layout="total, sizes, prev, pager, next" @current-change="load" @size-change="search" />
    <el-dialog v-model="detail" title="离校核查" width="min(850px, 94vw)">
      <el-table :data="items" border>
        <el-table-column prop="label" label="核查项" min-width="110" />
        <el-table-column prop="department" label="责任部门" min-width="110" />
        <el-table-column label="结果" width="90"><template #default="{row}">{{ labels[row.status] }}</template></el-table-column>
        <el-table-column prop="evidence" label="核查依据" min-width="180" show-overflow-tooltip />
        <AdaptiveActionColumn v-if="selected?.status === 'OPEN'" label="操作" width="150">
          <template #default="{row}">
            <span v-permission="['education:graduation-audit:approve']">
              <template v-if="row.verify_kind === 'MANUAL'">
                <el-button link type="success" @click="verify(row,true)">通过</el-button>
                <el-button link type="danger" @click="verify(row,false)">不通过</el-button>
              </template>
              <el-button v-else link type="primary" @click="verify(row,true)">重新核查</el-button>
            </span>
          </template>
        </AdaptiveActionColumn>
      </el-table>
      <template #footer><el-button v-if="selected?.status === 'OPEN'" v-permission="['education:graduation-audit:approve']" type="primary" @click="finish">办结离校</el-button></template>
    </el-dialog>
    <el-dialog v-model="configuration" title="离校核查项配置" width="min(780px, 94vw)">
      <el-button @click="editRule()">新增核查项</el-button>
      <el-table :data="rules" border>
        <el-table-column prop="label" label="核查项" />
        <el-table-column label="核查方式"><template #default="{row}">{{ kinds[row.verify_kind] }}</template></el-table-column>
        <el-table-column label="状态" width="90"><template #default="{row}">{{ row.active ? '启用' : '停用' }}</template></el-table-column>
        <AdaptiveActionColumn label="操作" width="95"><template #default="{row}"><el-button link @click="editRule(row)">编辑</el-button></template></AdaptiveActionColumn>
      </el-table>
      <el-form v-if="draft" label-width="100px">
        <el-form-item label="核查编码"><el-input v-model="draft.code" maxlength="32" placeholder="例如 LIBRARY" /></el-form-item>
        <el-form-item label="核查名称"><el-input v-model="draft.label" maxlength="120" /></el-form-item>
        <el-form-item label="核查方式"><el-select v-model="draft.kind"><el-option v-for="(label,value) in kinds" :key="value" :label="label" :value="value" /></el-select></el-form-item>
        <el-form-item v-if="draft.kind === 'MANUAL'" label="责任部门">
          <el-select v-model="draft.departmentId" filterable placeholder="选择责任部门"><el-option v-for="department in departments" :key="department.id" :label="department.label" :value="department.id" /></el-select>
        </el-form-item>
        <el-form-item label="启用"><el-switch v-model="draft.active" /></el-form-item>
        <el-form-item><el-button type="primary" :loading="saving" :disabled="!draft.label || !draft.code || draft.kind === 'MANUAL' && !draft.departmentId" @click="save">保存核查项</el-button></el-form-item>
      </el-form>
    </el-dialog>
  </section>
</template>

<style scoped>
.clearance { margin-top: 24px; }
.toolbar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.toolbar .el-input, .toolbar .el-select { width: 220px; }
.el-pagination { justify-content: flex-end; margin-top: 12px; }
.el-form { margin-top: 18px; }
</style>
