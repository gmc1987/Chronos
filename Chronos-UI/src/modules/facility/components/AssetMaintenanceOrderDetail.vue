<template>
  <section v-if="order">
    <el-descriptions :column="2" border>
      <el-descriptions-item label="工单">{{ order.title }}</el-descriptions-item>
      <el-descriptions-item label="状态">{{ states[order.status] }}</el-descriptions-item>
      <el-descriptions-item label="资产">{{ order.asset_code }} · {{ order.asset_name }}</el-descriptions-item>
      <el-descriptions-item label="维保人员">{{ order.technician_name || '待指派' }}</el-descriptions-item>
      <el-descriptions-item label="维保说明" :span="2">{{ order.description }}</el-descriptions-item>
    </el-descriptions>
    <el-form class="work-actions" label-width="110px" @submit.prevent>
      <template v-if="canManage && ['OPEN','ASSIGNED'].includes(order.status)">
        <el-form-item label="维保人员">
          <AssetDirectoryPicker v-model="employee" :organization-id="order.organization_id" kind="ACCOUNT" placeholder="搜索本机构教职工" />
        </el-form-item>
        <el-form-item><el-button :disabled="!employee" type="primary" :loading="busy" @click="act('assign', { employeeId: employee })">确定派单</el-button></el-form-item>
      </template>
      <el-form-item v-if="!management && order.status === 'ASSIGNED'">
        <el-button type="primary" :loading="busy" @click="act('start')">确认开工</el-button>
      </el-form-item>
      <template v-if="!management && order.status === 'IN_PROGRESS'">
        <el-form-item label="维修结果" required><el-input v-model="note" type="textarea" maxlength="2000" /></el-form-item>
        <el-form-item label="完工照片" required>
          <input type="file" aria-label="完工照片" accept=".png,.jpg,.jpeg" @change="photo = $event.target.files?.[0] || null" />
        </el-form-item>
        <el-form-item><el-button type="primary" :loading="busy" :disabled="!note.trim() || !photo" @click="finish">提交完工</el-button></el-form-item>
      </template>
      <template v-if="canManage && order.status === 'AWAITING_ACCEPTANCE'">
        <el-form-item label="验收意见" required><el-input v-model="note" type="textarea" maxlength="2000" /></el-form-item>
        <el-form-item label="验收后资产状态">
          <el-select v-model="assetStatus">
            <el-option label="在用" value="IN_SERVICE" />
            <el-option label="停用" value="OUT_OF_SERVICE" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button :disabled="!note.trim()" type="warning" plain :loading="busy" @click="act('rework', { note })">退回返工</el-button>
          <el-button :disabled="!note.trim()" type="primary" :loading="busy" @click="act('accept', { note, assetStatus })">验收通过</el-button>
        </el-form-item>
      </template>
      <el-form-item v-if="canManage && ['OPEN','ASSIGNED','IN_PROGRESS'].includes(order.status)">
        <el-button link type="danger" :disabled="busy" @click="cancel">取消工单</el-button>
      </el-form-item>
    </el-form>
    <h3>办理记录</h3>
    <el-form inline class="asset-filters" @submit.prevent="historyPage = 1; loadHistory()">
      <el-form-item label="关键词"><el-input v-model="historyKeyword" clearable placeholder="处理人或意见" /></el-form-item>
      <el-form-item label="状态"><el-select v-model="historyStatus" clearable>
        <el-option v-for="(label, value) in states" :key="value" :label="label" :value="value" />
      </el-select></el-form-item>
      <el-form-item><el-button native-type="submit" type="primary">查询记录</el-button></el-form-item>
    </el-form>
    <el-table :data="events" v-loading="historyLoading" border>
      <el-table-column label="操作" width="110"><template #default="{ row }">{{ actions[row.action] }}</template></el-table-column>
      <el-table-column prop="actor" label="处理人" width="130" />
      <el-table-column prop="note" label="处理记录" min-width="175" />
      <el-table-column label="完工照片" width="110"><template #default="{ row }">
        <AssetImagePreview v-if="row.photo_id" :path="assetMaintenancePhoto(management, id, row.photo_id)" thumbnail />
      </template></el-table-column>
      <el-table-column label="处理时间" width="170"><template #default="{ row }">{{ assetWorkTime(row.occurred_at) }}</template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="historyPage" :total="historyTotal" :page-size="10"
      layout="total,prev,pager,next" class="asset-pagination" @current-change="loadHistory" />
  </section>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AssetDirectoryPicker from './AssetDirectoryPicker.vue'
import AssetImagePreview from './AssetImagePreview.vue'
import { assetMaintenanceAction, assetMaintenanceDetail, assetMaintenanceHistory, assetMaintenancePhoto, submitAssetMaintenancePhoto } from '../api'
import { assetWorkTime, maintenanceActions as actions, maintenanceStates as states } from '../assetWorkLabels'

const props = defineProps({ id: { type: String, required: true }, management: Boolean, canManage: Boolean })
const emit = defineEmits(['updated'])
const order = ref(null), employee = ref(''), note = ref(''), photo = ref(null)
const assetStatus = ref('IN_SERVICE'), busy = ref(false)
const events = ref([]), historyPage = ref(1), historyTotal = ref(0), historyKeyword = ref('')
const historyStatus = ref(''), historyLoading = ref(false)
let historyVersion = 0
async function loadHistory() {
  const version = ++historyVersion
  historyLoading.value = true
  try {
    const { data } = await assetMaintenanceHistory(props.management, props.id, {
      page: historyPage.value - 1, size: 10, keyword: historyKeyword.value, status: historyStatus.value,
    })
    if (version !== historyVersion) return
    events.value = data.content
    historyTotal.value = data.totalElements
  } finally { if (version === historyVersion) historyLoading.value = false }
}
async function refresh() {
  order.value = (await assetMaintenanceDetail(props.management, props.id)).data
  await loadHistory()
}
onMounted(refresh)
async function update(run, message) {
  if (busy.value) return
  busy.value = true
  try {
    await run()
    note.value = ''
    photo.value = null
    employee.value = ''
    historyPage.value = 1
    await refresh()
    emit('updated')
    ElMessage.success(message)
  } finally { busy.value = false }
}
function act(action, payload) {
  return update(() => assetMaintenanceAction(props.management, props.id, action, payload), '工单已更新')
}
function finish() {
  return update(() => submitAssetMaintenancePhoto(props.id, note.value, photo.value), '已提交完工，等待验收')
}
async function cancel() {
  let value
  try {
    ({ value } = await ElMessageBox.prompt('填写取消原因', '取消工单', {
      inputValidator: input => !!input?.trim() || '请填写取消原因',
    }))
  } catch { return }
  return act('cancel', { note: value })
}
</script>

<style scoped>
.work-actions { margin-top: 12px; }
</style>
