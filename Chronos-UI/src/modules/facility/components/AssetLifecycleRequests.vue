<template>
  <div>
    <el-form inline class="asset-filters" @submit.prevent="search">
      <el-form-item label="所属机构"><OrganizationSelect v-model="organizationId" context-key="asset-management" /></el-form-item>
      <el-form-item label="关键词"><el-input v-model="filters.keyword" clearable placeholder="标题、申请人或说明" /></el-form-item>
      <el-form-item label="类型">
        <el-select v-model="filters.operation" clearable>
          <el-option v-for="(label, value) in operations" :key="value" :value="value" :label="label" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filters.status" clearable>
          <el-option label="待审核" value="PENDING_REVIEW" />
          <el-option label="待出库交接" value="AWAITING_HANDOVER" />
          <el-option label="待领用人签收" value="AWAITING_RECEIPT" />
          <el-option label="已完成" value="COMPLETED" />
          <el-option label="已驳回" value="REJECTED" />
          <el-option label="已撤回" value="WITHDRAWN" />
          <el-option label="已终止" value="TERMINATED" />
        </el-select>
      </el-form-item>
      <el-form-item><el-button type="primary" native-type="submit">查询</el-button><el-button @click="reset">重置</el-button></el-form-item>
    </el-form>
    <el-button v-if="canSubmit" type="primary" :disabled="!organizationId" @click="openSubmit('ACQUIRE')">批量入库</el-button>
    <el-button v-if="canSubmit || canPublishStocktake" :disabled="!organizationId" @click="openSubmit(canSubmit ? 'TRANSFER' : 'STOCKTAKE')">发起其他资产申请</el-button>
    <el-table v-loading="loading" :data="rows" border class="requests">
      <el-table-column label="类型" width="150">
        <template #default="{ row }">{{ operationLabel(row.operation) }}</template>
      </el-table-column>
      <el-table-column prop="title" label="申请标题" min-width="200" />
      <el-table-column label="资产数量" width="100">
        <template #default="{ row }">{{ row.operation === 'ACQUIRE' ? row.batch_count || 1 : '—' }}</template>
      </el-table-column>
      <el-table-column prop="requested_by" label="发起人" width="150" />
      <el-table-column label="状态" width="120">
        <template #default="{ row }">{{ statusLabel(row) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120">
        <template #default="{ row }"><el-button link type="primary" @click="openDetail(row.id)">查看</el-button></template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50,100]"
      :total="total" layout="total, sizes, prev, pager, next" class="asset-pagination" />

    <el-dialog v-model="submitting"  :title="form.operation === 'ACQUIRE' ? '批量入库申请' : '发起资产申请'" width="min(960px, 94vw)" destroy-on-close>
      <el-form label-width="135px">
        <el-form-item v-if="form.operation !== 'ACQUIRE'" label="申请类型">
          <el-select v-model="form.operation">
            <el-option v-for="(label, value) in otherOperations" :key="value" :value="value" :label="label" />
          </el-select>
        </el-form-item>
        <AssetStocktakePublishFields v-if="form.operation === 'STOCKTAKE'" :organization-id="organizationId" :form="stocktakeForm" />
        <el-form-item v-if="form.operation !== 'STOCKTAKE'" label="申请标题"><el-input v-model="form.title" maxlength="200" /></el-form-item>
        <el-form-item v-if="form.operation !== 'STOCKTAKE'" label="申请说明"><el-input v-model="form.reason" type="textarea" maxlength="2000" /></el-form-item>
        <template v-if="form.operation === 'ACQUIRE'">
          <el-form-item label="资产文件" required>
            <div class="file-controls">
              <input type="file" aria-label="资产文件" accept=".xlsx,.xls,.csv" @change="selectFile" />
              <el-button @click="downloadTemplate">下载导入模板</el-button>
              <el-button type="primary" plain :disabled="!selectedFile" :loading="validating" @click="validateFile">校验文件</el-button>
            </div>
            <div class="file-hint">支持 XLSX、XLS 和 UTF-8 CSV，单个文件最多 500 条、5 MB。所属单位为空时使用当前机构。</div>
            <div class="file-hint">优先填写场地编码，也可填写完整存放路径。原地点无法唯一匹配时会标记为地点待确认。</div>
            <div class="file-hint">如需导入图片，将 PNG 或 JPEG 插入 Excel 对应行的「资产图片」列，每条资产一张。</div>
          </el-form-item>
          <el-alert v-if="fileErrors.length" type="error" :closable="false" show-icon
            :title="`文件校验失败，共 ${fileErrors.length} 项问题`">
            <ul class="row-errors">
              <li v-for="error in fileErrors" :key="`${error.row}-${error.message}`">{{ error.row ? `第 ${error.row} 行 · ` : '' }}{{ error.message }}</li>
            </ul>
          </el-alert>
          <AssetAcquisitionBatch v-if="batch.length" :rows="batch" :dictionary="dictionary" :images="batchImages" />
        </template>
        <el-form-item v-if="['TRANSFER', 'RETIRE', 'ISSUE'].includes(form.operation)" label="资产">
          <FacilityRecordPicker v-model="form.assetId" :organization-id="organizationId" :eligible-only="true" placeholder="搜索资产编号或名称" />
        </el-form-item>
        <template v-if="form.operation === 'ISSUE'">
          <el-form-item label="领用部门" required>
            <AssetDirectoryPicker v-model="form.issue.departmentId" :organization-id="organizationId" kind="DEPARTMENT"
              placeholder="选择领用部门" @change="form.issue.employeeId = ''" />
          </el-form-item>
          <el-form-item label="领用人" required>
            <AssetDirectoryPicker v-model="form.issue.employeeId" :organization-id="organizationId" :department-id="form.issue.departmentId"
              kind="ACCOUNT" placeholder="选择已开通账号的教职工" :disabled="!form.issue.departmentId" />
          </el-form-item>
          <el-form-item label="出库后存放场地" required>
            <AssetDirectoryPicker v-model="form.issue.venueId" :organization-id="organizationId" kind="VENUE" placeholder="搜索场地" />
          </el-form-item>
          <el-form-item label="位置备注"><el-input v-model="form.issue.locationRemark" maxlength="300" /></el-form-item>
        </template>
        <template v-if="form.operation === 'TRANSFER'">
          <el-form-item label="调入机构"><OrganizationSelect v-model="form.destinationId" context-key="asset-transfer-destination" @update:model-value="form.destinationVenueId = ''" /></el-form-item>
          <el-form-item label="调入场地" required>
            <AssetDirectoryPicker v-model="form.destinationVenueId" :key="form.destinationId" :organization-id="form.destinationId"
              kind="VENUE" placeholder="搜索调入机构的场地" />
          </el-form-item>
          <el-form-item label="位置备注"><el-input v-model="form.destinationLocationRemark" maxlength="300" /></el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="submitting = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="validating || (form.operation === 'ACQUIRE' && !batch.length)"
          @click="submit">{{ form.operation === 'STOCKTAKE' ? '发布盘点任务' : '提交审核' }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="showingDetail" title="资产申请详情" width="min(960px, 94vw)">
      <template v-if="current">
        <el-descriptions :column="1" border>
          <el-descriptions-item label="申请标题">{{ current.title }}</el-descriptions-item>
          <el-descriptions-item label="类型">{{ operationLabel(current.operation) }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ statusLabel(current) }}</el-descriptions-item>
          <el-descriptions-item label="发起人">{{ current.requested_by }}</el-descriptions-item>
          <el-descriptions-item label="流程中心">
            <el-button v-if="current.workflow_instance_id" type="primary" link
              @click="router.push(`/portal/workflow-instances/${current.workflow_instance_id}/forms`)">查看流程</el-button>
            <span v-else-if="pendingStatuses.includes(current.status)">待生成历史审批任务</span>
            <span v-else>历史审批记录</span>
          </el-descriptions-item>
          <el-descriptions-item label="申请说明">{{ current.reason }}</el-descriptions-item>
          <el-descriptions-item v-if="current.details?.batch?.length" label="批次资产数量">
            {{ current.details.batch.length }} 条
            <span v-if="current.status === 'COMPLETED'">，已生成 {{ current.batchAssetIds?.length || 0 }} 张卡片</span>
          </el-descriptions-item>
          <el-descriptions-item v-if="current.details?.destinationLocation" label="调入位置">
            {{ current.details.destinationLocation }}
          </el-descriptions-item>
          <el-descriptions-item v-if="current.assetSummary" label="资产">{{ current.assetSummary.assetName }}（{{ current.assetSummary.assetCode }}）</el-descriptions-item>
          <template v-if="current.details?.issue">
            <el-descriptions-item label="领用部门">{{ current.details.issue.departmentName }}</el-descriptions-item>
            <el-descriptions-item label="领用人">{{ current.details.issue.employeeName }}</el-descriptions-item>
            <el-descriptions-item label="出库后存放地点">{{ current.details.issue.location }}</el-descriptions-item>
            <el-descriptions-item v-if="current.details.issue.locationRemark" label="位置备注">{{ current.details.issue.locationRemark }}</el-descriptions-item>
            <el-descriptions-item v-if="current.handed_over_by" label="交接记录">{{ current.handed_over_by }} · {{ formatInstant(current.handed_over_at) }}</el-descriptions-item>
            <el-descriptions-item v-if="current.received_by" label="签收记录">{{ current.received_by }} · {{ formatInstant(current.received_at) }}</el-descriptions-item>
          </template>
        </el-descriptions>
        <AssetAcquisitionBatch v-if="current.details?.batch?.length" class="requests" :rows="current.details.batch" :dictionary="dictionary" :request-id="current.id" />
        <AssetRegistryDetails v-else-if="current.details?.asset" class="requests" :asset="current.details.asset" :dictionary="dictionary" :request-id="current.id" />
        <el-table v-if="current.decisions.length" :data="current.decisions" class="requests">
          <el-table-column v-if="current.operation !== 'ACQUIRE' || current.decisions.length > 1"
            prop="review_level" :label="current.operation === 'ACQUIRE' ? '历史审批顺序' : '审批级别'" width="120" />
          <el-table-column prop="reviewer" label="审批人" width="145" />
          <el-table-column label="结果" width="100"><template #default="{ row }">{{ row.approved ? '通过' : '驳回' }}</template></el-table-column>
          <el-table-column prop="comment_text" label="审批意见" />
          <el-table-column prop="decided_at" label="审批时间" width="175" />
        </el-table>
      </template>
      <template #footer>
        <el-button @click="showingDetail = false">关闭</el-button>
        <template v-if="canSubmit && current?.status === 'AWAITING_HANDOVER'">
          <el-button :disabled="saving" @click="finishIssue('cancel-issue')">取消出库</el-button>
          <el-button type="primary" :loading="saving" @click="finishIssue('handover')">登记实物交接</el-button>
        </template>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import { hasAdminPermission } from '../../../store/auth'
import { assetIssueAction, assetLifecyclePage, assetLifecycleDetail, submitAssetLifecycleRequest, previewAssetAcquisitionImport } from '../api'

import AssetStocktakePublishFields from './AssetStocktakePublishFields.vue'
import { publishAssetStocktake } from '../api'
import AssetDirectoryPicker from './AssetDirectoryPicker.vue'
import FacilityRecordPicker from './FacilityRecordPicker.vue'
import { useFacilityPage } from '../useFacilityPage'
import AssetAcquisitionBatch from './AssetAcquisitionBatch.vue'
import AssetRegistryDetails from './AssetRegistryDetails.vue'


defineProps({ dictionary: { type: Object, required: true } })
const organizationId = ref('')
const router = useRouter()
const { filters, rows, page, size, total, loading, load, search, reset } =
  useFacilityPage(organizationId, assetLifecyclePage, { keyword: '', operation: '', status: '' })
const operations = { ISSUE: '资产出库', ACQUIRE: '资产入库', TRANSFER: '资产调拨', RETIRE: '资产报废' }
const canPublishStocktake = hasAdminPermission('facility:asset-lifecycle:review')
const canSubmit = hasAdminPermission('facility:asset:manage')
const otherOperations = {
  ...(canSubmit ? { ISSUE: operations.ISSUE, TRANSFER: operations.TRANSFER, RETIRE: operations.RETIRE } : {}),
  ...(canPublishStocktake ? { STOCKTAKE: '资产盘点' } : {}),
}
const stocktakeForm = reactive({ title: '', departmentId: '', venueId: '', publishAt: null })
const operationLabel = operation => operations[operation] || '历史业务'
const statuses = { AWAITING_HANDOVER: '待出库交接', AWAITING_RECEIPT: '待领用人签收', PENDING_REVIEW: '待审核', FIRST_REVIEW: '待一级审批', SECOND_REVIEW: '待二级审批', COMPLETED: '已完成', REJECTED: '已驳回', WITHDRAWN: '已撤回', TERMINATED: '已终止' }
const pendingStatuses = ['PENDING_REVIEW', 'FIRST_REVIEW', 'SECOND_REVIEW']
const statusLabel = row => row.operation === 'ACQUIRE' && pendingStatuses.includes(row.status)
  ? statuses.PENDING_REVIEW
  : statuses[row.status]
const blankForm = () => ({
  issue: { departmentId: '', employeeId: '', venueId: '', locationRemark: '' },
  operation: 'ACQUIRE', title: '', reason: '', assetId: '', destinationId: '', destinationVenueId: '', destinationLocationRemark: '',
})
const form = reactive(blankForm())
const selectedFile = ref(null)
const batch = ref([])
const batchImages = ref({})
const validating = ref(false)
const fileErrors = ref([])
let previewVersion = 0
const saving = ref(false)
const submitting = ref(false)
const showingDetail = ref(false)
const current = ref(null)
watch(organizationId, () => {
  showingDetail.value = false
  current.value = null
  submitting.value = false
  resetFile()
})

function resetFile() {
  ++previewVersion
  selectedFile.value = null
  batch.value = []
  batchImages.value = {}
  fileErrors.value = []
  validating.value = false
}

const formatInstant = value => value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—'

function openSubmit(operation) {
  Object.assign(stocktakeForm, { title: '', departmentId: '', venueId: '', publishAt: null })
  resetFile()
  Object.assign(form, blankForm(), { operation })
  submitting.value = true
}

function selectFile(event) {
  resetFile()
  selectedFile.value = event.target.files?.[0] || null
}

function downloadTemplate() {
  const headers = ['ID', '资产类型', '资产编号', '序列号', '资产名称', '资产状态', '所属单位', '责任人',
    '存放地点', '所属部门', '职位', '品牌', '型号', '规格', '采购时间', '资产来源', '资产价值',
    '质保时长', '报废年限', '资产图片', '备注', '最后操作时间', '场地编码', '位置备注']
  const url = URL.createObjectURL(new Blob(['\uFEFF', headers.join(','), '\r\n'], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = '资产批量入库模板.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

async function validateFile() {
  if (!selectedFile.value || !organizationId.value) return
  const version = ++previewVersion
  const file = selectedFile.value
  batch.value = []
  batchImages.value = {}
  fileErrors.value = []
  validating.value = true
  try {
    const { data } = await previewAssetAcquisitionImport(organizationId.value, file)
    if (version !== previewVersion) return
    batch.value = data.rows
    batchImages.value = data.images || {}
    fileErrors.value = data.errors
    if (batch.value.length && !form.title.trim()) form.title = `资产批量入库 · ${file.name}`.slice(0, 200)
  } catch (error) {
    if (version === previewVersion) fileErrors.value = [{ message: error.message || '资产文件校验失败' }]
  } finally {
    if (version === previewVersion) validating.value = false
  }
}

async function submit() {
  if (form.operation === 'ISSUE' && (!form.issue.departmentId || !form.issue.employeeId || !form.issue.venueId)) {
    return ElMessage.warning('请选择领用部门、领用人和存放场地')
  }
  if (form.operation === 'TRANSFER' && !form.destinationVenueId) {
    ElMessage.warning('请选择调入场地')
    return
  }
  saving.value = true
  try {
    if (form.operation === 'STOCKTAKE') {
      await publishAssetStocktake({ ...stocktakeForm, organizationId: organizationId.value, publishAt: stocktakeForm.publishAt?.toISOString() })
      submitting.value = false
      await router.push({ name: 'admin-asset-stocktakes', query: { organizationId: organizationId.value } })
      return
    }
    const payload = { ...form, organizationId: organizationId.value }
    if (form.operation === 'ACQUIRE') {
      payload.batch = batch.value
      payload.images = batchImages.value
    }
    await submitAssetLifecycleRequest(payload)
    ElMessage.success('资产申请已提交，审批待办已生成')
    submitting.value = false
    if (page.value === 1) await load()
    else page.value = 1
  } finally {
    saving.value = false
  }
}

async function finishIssue(action) {
  const id = current.value.id
  const handover = action === 'handover'
  try {
    await ElMessageBox.confirm(handover ? '确认实物已交给指定领用人？登记后由领用人在门户签收。' : '确认取消这笔尚未交接的出库申请？',
      handover ? '登记实物交接' : '取消出库', { type: 'warning' })
  } catch { return }
  saving.value = true
  try {
    await assetIssueAction(id, action)
    ElMessage.success(handover ? '已登记交接，等待领用人签收' : '已取消出库申请')
    await openDetail(id)
    await load()
  } finally { saving.value = false }
}

async function openDetail(id) {
  const organization = organizationId.value
  const result = await assetLifecycleDetail(id)
  if (organizationId.value !== organization) return
  current.value = result.data
  showingDetail.value = true
}

</script>

<style scoped>
.requests {
  margin-top: 12px;
}
.file-controls { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.file-hint { width: 100%; color: var(--el-text-color-secondary); font-size: 12px; }
.row-errors { max-height: 180px; overflow: auto; margin: 6px 0 0; padding-left: 18px; }
</style>
