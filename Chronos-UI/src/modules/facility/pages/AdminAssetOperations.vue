<template>
  <section :class="{ 'asset-page': !embedded }">
    <h2 v-if="!embedded">{{ configuration.title }}</h2>
    <el-form inline class="asset-filters" @submit.prevent="search">
      <el-form-item label="所属机构"><OrganizationSelect v-model="organizationId" context-key="asset-management" /></el-form-item>
      <el-form-item label="关键词"><el-input v-model="filters.keyword" :placeholder="configuration.placeholder" clearable /></el-form-item>
      <el-form-item :label="configuration.filterLabel">
        <el-select v-model="filters.status" clearable>
          <el-option v-for="(label, value) in configuration.statuses" :key="value" :label="label" :value="value" />
        </el-select>
      </el-form-item>
      <el-form-item><el-button type="primary" native-type="submit">查询</el-button><el-button @click="reset">重置</el-button></el-form-item>
    </el-form>
    <div v-if="canManage" class="asset-actions">
      <el-button type="primary" :disabled="!organizationId" @click="dialog = true">{{ configuration.create }}</el-button>
    </div>
    <el-table :data="rows" v-loading="loading" border>
      <el-table-column v-for="column in configuration.columns" :key="column.key" :label="column.label" :min-width="column.width || 110">
        <template #default="{ row }">{{ cell(column, row) }}</template>
      </el-table-column>
      <el-table-column v-if="canManage && configuration.finish" label="操作" width="112" fixed="right">
        <template #default="{ row }">
          <el-button v-if="configuration.canFinish(row)" link type="success" @click="finish(row)">{{ configuration.finish }}</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50,100]"
      :total="total" layout="total, sizes, prev, pager, next" class="asset-pagination" />

    <el-dialog v-model="dialog" :title="configuration.create" width="min(650px,94vw)" destroy-on-close>
      <el-form label-width="110px">
        <template v-if="kind === 'maintenance'">
          <el-form-item label="资产"><FacilityRecordPicker v-model="planForm.assetId" :organization-id="organizationId" placeholder="搜索资产编号或名称" /></el-form-item>
          <el-form-item label="计划名称"><el-input v-model="planForm.planName" /></el-form-item>
          <el-form-item label="周期天数"><el-input-number v-model="planForm.intervalDays" :min="1" /></el-form-item>
          <el-form-item label="首次到期"><el-date-picker v-model="planForm.nextDueDate" value-format="YYYY-MM-DD" /></el-form-item>
          <el-form-item label="负责人账号"><el-input v-model="planForm.assignedUsername" /></el-form-item>
          <el-form-item label="检查清单"><el-input v-model="planForm.checklist" type="textarea" /></el-form-item>
        </template>
        <template v-if="kind === 'inventory'">
          <el-form-item label="物料"><FacilityRecordPicker v-model="inventoryForm.materialId" :organization-id="organizationId" kind="material" placeholder="搜索物料名称或编码" /></el-form-item>
          <el-form-item label="变动类型">
            <el-select v-model="inventoryForm.transactionType"><el-option v-for="(label, value) in configuration.statuses" :key="value" :label="label" :value="value" /></el-select>
          </el-form-item>
          <el-form-item label="数量"><el-input-number v-model="inventoryForm.quantity" :precision="3" /></el-form-item>
          <el-form-item label="原因"><el-input v-model="inventoryForm.reason" /></el-form-item>
        </template>
        <template v-if="kind === 'incidents'">
          <el-form-item label="关联资产"><FacilityRecordPicker v-model="incidentForm.assetId" :organization-id="organizationId" placeholder="搜索资产编号或名称" /></el-form-item>
          <el-form-item label="事件等级">
            <el-select v-model="incidentForm.severity"><el-option v-for="(label, value) in severityLabels" :key="value" :label="label" :value="value" /></el-select>
          </el-form-item>
          <el-form-item label="事件描述"><el-input v-model="incidentForm.description" type="textarea" /></el-form-item>
          <el-form-item label="应急处置"><el-input v-model="incidentForm.emergencyAction" type="textarea" /></el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import { hasAdminPermission } from '../../../store/auth'
import FacilityRecordPicker from '../components/FacilityRecordPicker.vue'
import { useFacilityPage } from '../useFacilityPage'
import {
  adjustInventory, closeFacilitySafetyIncident, completePreventivePlan, createPreventivePlan,
  inventoryTransactionPage, preventivePlanPage, reportFacilitySafetyIncident, safetyIncidentPage,
} from '../api'

const props = defineProps({ kind: { type: String, required: true }, embedded: Boolean })
const organizationId = ref('')
const severityLabels = { LOW: '低', MEDIUM: '中', HIGH: '高', CRITICAL: '重大' }
const planForm = reactive({ assetId: '', planName: '', intervalDays: 30, nextDueDate: '', assignedUsername: '', checklist: '' })
const inventoryForm = reactive({ materialId: '', transactionType: 'IN', quantity: 1, reason: '' })
const incidentForm = reactive({ assetId: '', severity: 'LOW', description: '', emergencyAction: '' })
const columns = items => items.map(([key, label, width]) => ({ key, label, width }))
const views = {
  maintenance: {
    title: '预防性保养', create: '新增保养计划', finish: '完成保养', filterLabel: '状态',
    placeholder: '计划名、资产或负责人', permission: 'facility:asset:manage', query: preventivePlanPage,
    statuses: { ACTIVE: '执行中', PAUSED: '暂停', OVERDUE: '已逾期' },
    columns: columns([
      ['planName', '计划名称', 165], ['assetName', '资产', 145], ['intervalDays', '周期（天）'], ['nextDueDate', '下次到期'],
      ['assignedUsername', '负责人', 125], ['checklist', '检查清单', 220], ['status', '状态'],
    ]),
    save: () => createPreventivePlan(planForm),
    canFinish: row => ['ACTIVE', 'OVERDUE'].includes(row.status), finishAction: completePreventivePlan,
  },
  inventory: {
    title: '库存流水', create: '登记库存变动', filterLabel: '变动类型',
    placeholder: '物料、原因或操作人', permission: 'facility:material:manage', query: inventoryTransactionPage,
    statuses: { IN: '入库', OUT: '出库', RETURN: '退库', ADJUST: '盘点调整' },
    columns: columns([
      ['materialName', '物料', 150], ['materialCode', '物料编码'], ['transactionType', '变动类型'], ['quantity', '变动数量'],
      ['beforeQuantity', '变动前'], ['afterQuantity', '变动后'], ['reason', '原因', 180],
      ['operatorUsername', '操作人'], ['createTime', '时间', 170],
    ]),
    save: () => adjustInventory({ ...inventoryForm, idempotencyKey: crypto.randomUUID?.() || `MANUAL:${Date.now()}` }),
  },
  incidents: {
    title: '安全事件', create: '上报安全事件', finish: '结案', filterLabel: '状态',
    placeholder: '事件描述、处置或资产', permission: 'facility:safety:manage', query: safetyIncidentPage,
    statuses: { REPORTED: '已上报', INVESTIGATING: '调查中', CLOSED: '已结案' },
    columns: columns([
      ['occurredAt', '发生时间', 170], ['severity', '等级'], ['assetName', '关联资产'],
      ['description', '事件描述', 200], ['emergencyAction', '应急处置', 180], ['status', '状态'],
    ]),
    save: () => reportFacilitySafetyIncident({ ...incidentForm, organizationId: organizationId.value }),
    canFinish: row => row.status !== 'CLOSED', finishAction: closeFacilitySafetyIncident,
  },
}
const configuration = computed(() => views[props.kind])
const canManage = computed(() => hasAdminPermission(configuration.value.permission))
const { filters, rows, page, size, total, loading, load, search, reset } =
  useFacilityPage(organizationId, params => configuration.value.query(params), { keyword: '', status: '' })
const dialog = ref(false)
const saving = ref(false)

function cell(column, row) {
  const value = row[column.key]
  if (value == null || value === '') return '—'
  if (['status', 'transactionType'].includes(column.key)) return configuration.value.statuses[value] || value
  if (column.key === 'severity') return severityLabels[value] || value
  if (['occurredAt', 'createTime'].includes(column.key)) return String(value).replace('T', ' ').slice(0, 19)
  return value
}

async function save() {
  saving.value = true
  try {
    await configuration.value.save()
    dialog.value = false
    ElMessage.success('已保存')
    await load()
  } finally {
    saving.value = false
  }
}

async function finish(row) {
  let confirmation
  try {
    confirmation = await ElMessageBox.prompt('填写处理说明', configuration.value.finish)
  } catch {
    return
  }
  await configuration.value.finishAction(row.id, confirmation.value)
  ElMessage.success('已保存')
  await load()
}

watch(() => props.kind, () => { dialog.value = false; reset() })

watch(organizationId, () => {
  dialog.value = false
  planForm.assetId = ''
  inventoryForm.materialId = ''
  incidentForm.assetId = ''
})
</script>

<style src="../assetPages.css"></style>
