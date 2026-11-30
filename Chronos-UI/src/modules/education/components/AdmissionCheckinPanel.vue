<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { approveCheckin, checkinDocuments, completeCheckin, downloadCheckinDocument, loadCheckins,
  requestCheckinDocuments, retryCheckinBatch, startCheckinBatch } from '../api/studentOperations'

const props = defineProps({ schoolId: String, classes: { type: Array, default: () => [] } })
const emit = defineEmits(['completed'])
const states = { WAITING: '未报到', NEEDS_DOCS: '待补件', SUBMITTED: '材料待审核', READY: '待建档', FAILED: '建档失败', COMPLETE: '已完成' }
const query = reactive({ keyword: '', status: '', page: 1, size: 10 })
const rows = ref([])
const total = ref(0)
const isLoading = ref(false)
const working = ref(false)
const batch = ref('')
const invite = ref('')
const invitation = ref(false)
const documents = ref([])
const evidenceDialog = ref(false)
const active = ref(null)
const completionDialog = ref(false)
const classId = ref('')
let sequence = 0
const eligible = computed(() => props.classes.filter(item =>
  item.gradeYear === active.value?.admission_year && item.campusId === props.schoolId
  && (!active.value?.admitted_major_id || active.value.admitted_major_id === item.majorId)
))

async function load() {
  const version = ++sequence
  if (!props.schoolId) { rows.value = []; total.value = 0; isLoading.value = false; return }
  isLoading.value = true
  try {
    const { data } = await loadCheckins({ ...query, page: query.page - 1, schoolId: props.schoolId })
    if (version !== sequence) return
    rows.value = data.content
    total.value = data.totalElements
  } finally { if (version === sequence) isLoading.value = false }
}
function search() { query.page = 1; return load() }
async function batchAction(retry) {
  if (!batch.value.trim() || working.value) return
  working.value = true
  try {
    const payload = { schoolId: props.schoolId, batch: batch.value.trim() }
    if (retry) {
      const { data } = await retryCheckinBatch(payload)
      ElMessage.success(`本轮成功 ${data.filter(item => item.completed).length} 条，失败 ${data.filter(item => !item.completed).length} 条`)
      emit('completed')
    } else {
      const { data } = await startCheckinBatch(payload)
      ElMessage.success(`已创建 ${data} 条报到任务`)
    }
    await search()
  } finally { working.value = false }
}
async function request(row) {
  let note
  try {
    note = (await ElMessageBox.prompt('说明需要补交的材料', '发起补件', {
      inputType: 'textarea', inputValidator: value => Boolean(value?.trim() && value.length <= 1000) || '请输入 1 至 1000 字',
      confirmButtonText: '生成链接'
    })).value
  } catch { return }
  const { data } = await requestCheckinDocuments(row.candidate_id, note.trim())
  invite.value = new URL('/admission-checkin#token=' + data.token, window.location.origin).href
  invitation.value = true
  await load()
}
async function showEvidence(row) {
  active.value = row
  documents.value = (await checkinDocuments(row.candidate_id)).data
  evidenceDialog.value = true
}
async function download(row) {
  const blob = await downloadCheckinDocument(active.value.candidate_id, row.file_id)
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = row.filename
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
async function approve(row) {
  await approveCheckin(row.candidate_id)
  evidenceDialog.value = false
  ElMessage.success('材料审核通过，可报到建档')
  await load()
}
function openComplete(row) {
  active.value = row
  classId.value = row.planned_class_id || ''
  completionDialog.value = true
}
async function complete() {
  working.value = true
  try {
    const { data } = await completeCheckin(active.value.candidate_id, classId.value)
    if (data.completed) {
      ElMessage.success(data.message)
      completionDialog.value = false
      emit('completed')
    } else ElMessage.error(data.message)
    await load()
  } finally { working.value = false }
}
watch(() => props.schoolId, search, { immediate: true })
defineExpose({ search })
</script>

<template>
  <section class="checkin-panel">
    <h3>报到工作台</h3>
    <el-empty v-if="!schoolId" description="请先选择所属机构" />
    <template v-else>
      <div class="checkin-toolbar">
        <el-input v-model="query.keyword" clearable placeholder="姓名、考生号或录取批次" @keyup.enter="search" />
        <el-select v-model="query.status" clearable placeholder="报到状态">
          <el-option v-for="(label, value) in states" :key="value" :value="value" :label="label" />
        </el-select>
        <el-button @click="search">查询报到任务</el-button>
      </div>
      <div v-permission="['education:admission:enroll','education:admission:manage']" class="checkin-toolbar">
        <el-input v-model="batch" placeholder="录取批次号" maxlength="64" />
        <el-button :disabled="!batch.trim()" :loading="working" @click="batchAction(false)">按批次创建任务</el-button>
        <el-button :disabled="!batch.trim()" :loading="working" @click="batchAction(true)">重试该批失败记录</el-button>
      </div>
      <el-table v-loading="isLoading" :data="rows" border>
        <el-table-column prop="student_name" label="姓名" min-width="140" />
        <el-table-column prop="candidate_no" label="考生号" min-width="150" />
        <el-table-column prop="source_batch_no" label="录取批次" min-width="145" />
        <el-table-column label="报到状态" width="110"><template #default="{row}">{{ states[row.status] }}</template></el-table-column>
        <el-table-column prop="student_no" label="学号" min-width="128" />
        <el-table-column prop="class_name" label="行政班" min-width="145" />
        <el-table-column label="住宿" width="100"><template #default="{row}">{{ row.has_bed ? '已分配' : '—' }}</template></el-table-column>
        <el-table-column prop="review_note" label="补件要求 / 失败原因" min-width="180" show-overflow-tooltip />
        <AdaptiveActionColumn label="操作" width="245">
          <template #default="{row}">
            <el-button v-if="['WAITING','NEEDS_DOCS','SUBMITTED'].includes(row.status)" v-permission="['education:admission:review','education:admission:manage']" link type="primary" @click="request(row)">发起补件</el-button>
            <el-button v-if="['SUBMITTED','READY','FAILED','COMPLETE'].includes(row.status)" v-permission="['education:admission:review','education:admission:manage']" link type="primary" @click="showEvidence(row)">查看材料</el-button>
            <el-button v-if="row.status === 'WAITING'" v-permission="['education:admission:review','education:admission:manage']" link type="success" @click="approve(row)">现场审核通过</el-button>
            <el-button v-if="['READY','FAILED'].includes(row.status)" v-permission="['education:admission:enroll','education:admission:manage']" link type="primary" @click="openComplete(row)">确认建档</el-button>
          </template>
        </AdaptiveActionColumn>
      </el-table>
      <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" :page-sizes="[10,20,50]" :total="total"
        layout="total, sizes, prev, pager, next" @current-change="load" @size-change="search" />
    </template>
    <el-dialog v-model="invitation" title="新生补件链接" width="580px" @closed="invite = ''">
      <p>请通过学校已核实的联系方式发给该学生。链接 72 小时有效，可提交一次。</p>
      <el-input :model-value="invite" aria-label="补件链接" readonly />
    </el-dialog>
    <el-dialog v-model="evidenceDialog" title="报到补件材料" width="580px">
      <el-empty v-if="!documents.length" description="暂无线上补件材料" />
      <ul v-else><li v-for="item in documents" :key="item.file_id"><el-button link type="primary" @click="download(item)">{{ item.filename }}</el-button></li></ul>
      <template #footer><el-button v-if="active?.status === 'SUBMITTED'" type="success" @click="approve(active)">材料审核通过</el-button></template>
    </el-dialog>
    <el-dialog v-model="completionDialog" title="确认报到建档" width="540px">
      <el-select v-model="classId" filterable placeholder="选择报到行政班" style="width:100%">
        <el-option v-for="item in eligible" :key="item.id" :label="item.className" :value="item.id" />
      </el-select>
      <template #footer><el-button :disabled="!classId" :loading="working" type="primary" @click="complete">生成学号和档案</el-button></template>
    </el-dialog>
  </section>
</template>

<style scoped>
.checkin-panel { margin: 20px 0; }
.checkin-toolbar { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 12px; }
.checkin-toolbar .el-input, .checkin-toolbar .el-select { width: 240px; }
.el-pagination { justify-content: flex-end; margin-top: 12px; }
</style>
