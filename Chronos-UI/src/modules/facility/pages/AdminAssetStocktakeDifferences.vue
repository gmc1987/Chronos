<template>
  <section class="asset-page">
    <h2>盘点差异处置</h2>
    <el-form inline class="asset-filters" @submit.prevent="search">
      <el-form-item label="所属机构"><OrganizationSelect v-model="organizationId" context-key="asset-management" /></el-form-item>
      <el-form-item label="关键词"><el-input v-model="filters.keyword" clearable placeholder="任务、资产编号、名称或备注" /></el-form-item>
      <el-form-item label="差异类型"><el-select v-model="filters.result" clearable>
        <el-option v-for="code in ['DAMAGED','MISSING','OTHER']" :key="code" :value="code" :label="stocktakeResultLabels[code]" />
      </el-select></el-form-item>
      <el-form-item label="状态"><el-select v-model="filters.status" clearable>
        <el-option v-for="(label, code) in states" :key="code" :value="code" :label="label" />
      </el-select></el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="resetSearch">重置</el-button>
      </el-form-item>
    </el-form>
    <el-tag v-if="stocktakeId" closable @close="resetSearch">按盘点任务筛选</el-tag>
    <el-table :data="rows" v-loading="loading" border>
      <el-table-column prop="asset_code" label="资产编号" width="130" />
      <el-table-column prop="asset_name" label="资产名称" min-width="160" />
      <el-table-column prop="stocktake_title" label="盘点任务" min-width="175" />
      <el-table-column label="差异类型" width="110"><template #default="{ row }">{{ stocktakeResultLabels[row.result] }}</template></el-table-column>
      <el-table-column prop="expected_location" label="盘点前存放地点" min-width="200" show-overflow-tooltip />
      <el-table-column label="处置状态" width="115"><template #default="{ row }">{{ states[row.status] }}</template></el-table-column>
      <el-table-column label="操作" width="105" fixed="right"><template #default="{ row }">
        <el-button link type="primary" @click="open(row.id)">查看处置</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50,100]" :total="total"
      layout="total, sizes, prev, pager, next" class="asset-pagination" />
    <el-dialog v-model="showing" title="差异处置详情" width="min(960px,96vw)" destroy-on-close>
      <el-descriptions v-if="record" :column="2" border>
        <el-descriptions-item label="资产">{{ record.asset_code }} · {{ record.asset_name }}</el-descriptions-item>
        <el-descriptions-item label="处置状态">{{ states[record.status] }}</el-descriptions-item>
        <el-descriptions-item label="盘点任务">{{ record.stocktake_title }} · 第 {{ record.attempt }} 轮</el-descriptions-item>
        <el-descriptions-item label="差异类型">{{ stocktakeResultLabels[record.result] }}</el-descriptions-item>
        <el-descriptions-item label="盘点前地点">{{ record.expected_location || '待确认' }}</el-descriptions-item>
        <el-descriptions-item label="盘点人">{{ record.recorded_by }}</el-descriptions-item>
        <el-descriptions-item label="差异说明" :span="2">{{ record.remark }}</el-descriptions-item>
        <el-descriptions-item v-if="record.workflow_instance_id" label="盘点复核">
          <router-link :to="`/portal/workflow-instances/${record.workflow_instance_id}/forms`">查看原复核</router-link>
        </el-descriptions-item>
        <el-descriptions-item v-if="record.work_order_id" label="维保工单">
          <router-link :to="{ name: 'admin-asset-maintenance', query: {
            organizationId: record.organization_id, assetId: record.asset_id, orderId: record.work_order_id,
          } }">{{ maintenanceStates[record.work_status] || '查看工单' }}</router-link>
        </el-descriptions-item>
      </el-descriptions>
      <el-form v-if="record && record.status !== 'CLOSED' && canManage" class="difference-actions" label-width="110px" @submit.prevent>
        <el-form-item label="处置方式">
          <el-select v-model="resolution" placeholder="请选择">
            <el-option v-for="code in options" :key="code" :value="code" :label="actions[code]" />
          </el-select>
        </el-form-item>
        <template v-if="resolution === 'VENUE_CORRECTED'">
          <el-form-item label="实物存放场地" required>
            <AssetDirectoryPicker v-model="venueId" :organization-id="organizationId" kind="VENUE" placeholder="选择核实后的存放场地" />
          </el-form-item>
          <el-form-item label="位置备注"><el-input v-model="locationRemark" maxlength="300" /></el-form-item>
        </template>
        <el-form-item label="处置说明" required><el-input v-model="note" type="textarea" maxlength="1500" /></el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" :disabled="!resolution || !note.trim() || resolution === 'VENUE_CORRECTED' && !venueId"
            @click="submit">{{ resolution === 'LINK_REPAIR' ? '转维保工单' : '确认结案' }}</el-button>
        </el-form-item>
      </el-form>
      <template v-if="record">
        <el-form inline @submit.prevent="logPage = 1; loadHistory()">
          <el-form-item label="处置记录"><el-input v-model="logKeyword" clearable placeholder="处理人或内容" /></el-form-item>
          <el-form-item><el-button native-type="submit">查询记录</el-button></el-form-item>
        </el-form>
        <el-table :data="history" border>
          <el-table-column label="处理结果" width="140"><template #default="{ row }">{{ actions[row.action] }}</template></el-table-column>
          <el-table-column prop="actor" label="处理人" width="145" />
          <el-table-column prop="note" label="处置说明" min-width="170" />
          <el-table-column label="场地变更" min-width="180"><template #default="{ row }">{{ row.after_location ? `${row.before_location} → ${row.after_location}` : '—' }}</template></el-table-column>
          <el-table-column label="处理时间" width="170"><template #default="{ row }">{{ assetWorkTime(row.occurred_at) }}</template></el-table-column>
        </el-table>
        <el-pagination v-model:current-page="logPage" :total="logTotal" :page-size="10" layout="total,prev,pager,next"
          class="asset-pagination" @current-change="loadHistory" />
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { hasAdminPermission } from '../../../store/auth'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import AssetDirectoryPicker from '../components/AssetDirectoryPicker.vue'
import { assetDifferenceAction, assetDifferenceHistory, assetStocktakeDifference, assetStocktakeDifferences } from '../api'
import { stocktakeResultLabels } from '../assetRegistry'
import { assetWorkTime, maintenanceStates } from '../assetWorkLabels'
import { useFacilityPage } from '../useFacilityPage'

const route = useRoute()
const queryText = key => typeof route.query[key] === 'string' ? route.query[key] : ''
const organizationId = ref(queryText('organizationId'))
const stocktakeId = ref(queryText('stocktakeId'))
const canManage = hasAdminPermission('facility:asset:manage')
const actions = {
  LINK_REPAIR: '转维保工单', REPAIR_COMPLETED: '维保完成', NO_REPAIR_REQUIRED: '核实无需维保',
  FOUND: '已找回', CONFIRMED_MISSING: '确认未找到', VENUE_CORRECTED: '更正存放场地', REVIEWED: '已核实',
}
const states = { OPEN: '待处置', IN_PROGRESS: '处理中', CLOSED: '已结案' }
const { rows, filters, page, size, total, loading, load, search, reset } =
  useFacilityPage(organizationId, params => assetStocktakeDifferences({ ...params, stocktakeId: stocktakeId.value }),
    { keyword: '', result: '', status: '' })
const showing = ref(false), record = ref(null), history = ref([]), logPage = ref(1), logTotal = ref(0), logKeyword = ref('')
const resolution = ref(''), note = ref(''), venueId = ref(''), locationRemark = ref(''), saving = ref(false)
const options = computed(() => {
  if (record.value?.result === 'DAMAGED') {
    const state = record.value.work_status
    if (state === 'COMPLETED') return ['REPAIR_COMPLETED']
    return !state || state === 'CANCELLED' ? ['LINK_REPAIR', 'NO_REPAIR_REQUIRED'] : []
  }
  if (record.value?.result === 'MISSING') return ['FOUND', 'CONFIRMED_MISSING', 'VENUE_CORRECTED']
  return ['VENUE_CORRECTED', 'REVIEWED']
})
let generation = 0
watch(organizationId, (_, previous) => {
  if (previous) stocktakeId.value = ''
  showing.value = false
  record.value = null
  generation++
})
function resetSearch() { stocktakeId.value = ''; reset() }
async function loadHistory() {
  const id = record.value?.id
  if (!id) return
  const version = ++generation
  const { data } = await assetDifferenceHistory(id, { keyword: logKeyword.value, page: logPage.value - 1, size: 10 })
  if (generation !== version) return
  history.value = data.content
  logTotal.value = data.totalElements
}
async function open(id) {
  const version = ++generation
  const { data } = await assetStocktakeDifference(id)
  if (version !== generation) return
  record.value = data
  history.value = []
  resolution.value = ''
  note.value = ''
  venueId.value = ''
  locationRemark.value = ''
  logPage.value = 1
  logKeyword.value = ''
  showing.value = true
  await loadHistory()
}
async function submit() {
  const id = record.value.id
  const action = resolution.value === 'LINK_REPAIR' ? 'repair' : 'resolve'
  saving.value = true
  try {
    await assetDifferenceAction(id, action, {
      resolution: resolution.value, note: note.value, venueId: venueId.value, locationRemark: locationRemark.value,
    })
    ElMessage.success(action === 'repair' ? '已关联维保工单' : '盘点差异已结案')
    await open(id)
    await load()
  } finally { saving.value = false }
}
</script>

<style src="../assetPages.css"></style>
<style scoped>.difference-actions { margin-top: 14px; }</style>
