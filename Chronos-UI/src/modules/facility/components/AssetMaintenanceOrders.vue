<template>
  <div>
    <el-form class="asset-filters" inline @submit.prevent="search">
      <el-form-item v-if="management" label="所属机构">
        <OrganizationSelect v-model="organizationId" context-key="asset-management" />
      </el-form-item>
      <el-form-item label="关键词"><el-input v-model="filters.keyword" clearable placeholder="资产名称、编号或工单标题" /></el-form-item>
      <el-form-item label="状态"><el-select v-model="filters.status" clearable>
        <el-option v-for="(label, value) in states" :key="value" :label="label" :value="value" />
      </el-select></el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </el-form-item>
    </el-form>
    <div v-if="management" class="asset-actions">
      <el-button v-if="canManage" :disabled="!organizationId" type="primary" @click="openCreate">新建资产维保</el-button>
      <router-link to="/portal/facility/asset-work?tab=maintenance"><el-button>我的维保工单</el-button></router-link>
      <el-tag v-if="assetId" closable @close="resetFilters">已按资产筛选</el-tag>
    </div>
    <el-table :data="rows" v-loading="loading" border>
      <el-table-column prop="title" label="维保工单" min-width="180" />
      <el-table-column prop="asset_code" label="资产编号" width="135" />
      <el-table-column prop="asset_name" label="资产名称" min-width="145" />
      <el-table-column prop="technician_name" label="维保人员" width="130" />
      <el-table-column label="状态" width="110"><template #default="{ row }">{{ states[row.status] }}</template></el-table-column>
      <el-table-column label="操作" width="95" fixed="right"><template #default="{ row }">
        <el-button link type="primary" @click="open(row.id)">详情</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50,100]" :total="total"
      layout="total, sizes, prev, pager, next" class="asset-pagination" />
    <el-dialog v-model="creating" title="新建资产维保" width="min(620px,94vw)" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="关联资产" required>
          <template v-if="assetId && form.assetId === assetId && selectedAssetLabel">{{ selectedAssetLabel }}</template>
          <FacilityRecordPicker v-else v-model="form.assetId" :organization-id="organizationId" :eligible-only="true" placeholder="搜索资产编号或名称" />
        </el-form-item>
        <el-form-item label="工单标题" required><el-input v-model="form.title" maxlength="200" /></el-form-item>
        <el-form-item label="维保说明" required><el-input v-model="form.description" type="textarea" maxlength="2000" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="creating = false">取消</el-button><el-button type="primary" :loading="saving" @click="create">创建工单</el-button></template>
    </el-dialog>
    <el-dialog v-model="showing" title="资产维保工单" width="min(950px,96vw)" destroy-on-close>
      <AssetMaintenanceOrderDetail v-if="currentId" :key="currentId" :id="currentId" :management="management"
        :can-manage="canManage" @updated="load" />
    </el-dialog>
  </div>
</template>
<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { hasAdminPermission } from '../../../store/auth'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import FacilityRecordPicker from './FacilityRecordPicker.vue'
import AssetMaintenanceOrderDetail from './AssetMaintenanceOrderDetail.vue'
import { useFacilityPage } from '../useFacilityPage'
import { assetMaintenanceOrders, createAssetMaintenance } from '../api'
import { maintenanceStates as states } from '../assetWorkLabels'

const props = defineProps({ management: Boolean })
const route = useRoute()
const orgQuery = () => typeof route.query.organizationId === 'string' ? route.query.organizationId : ''
const organizationId = ref(props.management ? orgQuery() : 'portal')
const assetId = ref(props.management && typeof route.query.assetId === 'string' ? route.query.assetId : '')
const selectedAssetLabel = computed(() => typeof route.query.assetLabel === 'string' ? route.query.assetLabel : '')
const canManage = props.management && hasAdminPermission('facility:asset:manage')
const { rows, filters, page, size, total, loading, load, search, reset } = useFacilityPage(organizationId,
  params => assetMaintenanceOrders(props.management, { ...params,
    organizationId: props.management ? params.organizationId : undefined, assetId: assetId.value,
  }), { keyword: '', status: '' })
const form = reactive({ assetId: assetId.value, title: '', description: '' })
const creating = ref(canManage && !!organizationId.value && !!assetId.value && route.query.create === '1'), showing = ref(false), saving = ref(false), currentId = ref('')
watch(organizationId, (next, previous) => {
  creating.value = false
  showing.value = false
  if (previous) assetId.value = ''
})
function resetFilters() { assetId.value = ''; reset() }
function openCreate() {
  Object.assign(form, { assetId: assetId.value, title: '', description: '' })
  creating.value = true
}
function open(id) { currentId.value = id; showing.value = true }
onMounted(() => {
  if (props.management && typeof route.query.orderId === 'string' && organizationId.value) open(route.query.orderId)
})
async function create() {
  if (!form.assetId || !form.title.trim() || !form.description.trim()) return ElMessage.warning('请填写资产、标题和维保说明')
  saving.value = true
  try {
    const { data } = await createAssetMaintenance({ ...form, organizationId: organizationId.value })
    creating.value = false
    ElMessage.success('资产维保工单已创建')
    await load()
    open(data)
  } finally { saving.value = false }
}
</script>
