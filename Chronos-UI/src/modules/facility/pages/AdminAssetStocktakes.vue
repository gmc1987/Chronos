<template>
  <section class="asset-page">
    <h2>资产盘点</h2>
    <el-form inline class="asset-filters" @submit.prevent="search">
      <el-form-item label="所属机构"><OrganizationSelect v-model="organizationId" context-key="asset-management" /></el-form-item>
      <el-form-item label="任务名称"><el-input v-model="filters.keyword" clearable /></el-form-item>
      <el-form-item label="状态"><el-select v-model="filters.status" clearable>
        <el-option v-for="(label, value) in taskStates" :key="value" :label="label" :value="value" />
      </el-select></el-form-item>
      <el-form-item><el-button type="primary" native-type="submit">查询</el-button><el-button @click="reset">重置</el-button></el-form-item>
    </el-form>
    <div class="asset-actions">
      <el-button v-if="canPublish" :disabled="!organizationId" type="primary" @click="openPublish">发布盘点任务</el-button>
      <el-button v-if="canCount" @click="$router.push('/portal/facility/asset-stocktakes')">我的盘点任务</el-button>
      <el-button :disabled="!organizationId" @click="openDifferences()">盘点差异处置</el-button>
    </div>
    <el-table :data="rows" v-loading="loading" border>
      <el-table-column prop="title" label="盘点名称" min-width="200" />
      <el-table-column prop="created_by" label="发起人" width="135" />
      <el-table-column label="发布时间" width="170"><template #default="{ row }">{{ localTime(row.published_at || row.publish_at) }}</template></el-table-column>
      <el-table-column label="状态" width="110"><template #default="{ row }">{{ taskStates[row.status] }}</template></el-table-column>
      <el-table-column prop="failure_reason" label="异常说明" min-width="165" />
      <el-table-column label="操作" width="150" fixed="right"><template #default="{ row }">
        <el-button link type="primary" @click="openDifferences(row.id)">差异</el-button>
        <el-button link type="primary" :disabled="['SCHEDULED','FAILED'].includes(row.status)" @click="openTask(row)">查看子任务</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50,100]" :total="total" layout="total, sizes, prev, pager, next" class="asset-pagination" />
    <el-dialog v-model="publishOpen" title="发布盘点任务" width="min(600px,94vw)" destroy-on-close>
      <el-form label-width="110px"><AssetStocktakePublishFields :organization-id="organizationId" :form="form" /></el-form>
      <template #footer><el-button @click="publishOpen = false">取消</el-button>
        <el-button type="primary" :loading="publishing" @click="publish">确定发布</el-button></template>
    </el-dialog>
    <el-dialog v-model="taskOpen" :title="task?.title" width="min(1000px,96vw)" destroy-on-close>
      <el-form inline class="asset-filters" @submit.prevent="groupPage = 1; loadGroups()">
        <el-form-item label="关键词"><el-input v-model="groupKeyword" clearable placeholder="部门、场地或负责人" /></el-form-item>
        <el-form-item label="状态"><el-select v-model="groupStatus" clearable style="width: 130px">
          <el-option v-for="(label, value) in groupStates" :key="value" :label="label" :value="value" />
        </el-select></el-form-item>
        <el-form-item><el-button type="primary" native-type="submit">查询</el-button></el-form-item>
      </el-form>
      <el-table :data="groups" border>
        <el-table-column label="部门" min-width="135"><template #default="{ row }">{{ row.department_name || '未分配部门' }}</template></el-table-column>
        <el-table-column prop="location" label="场地" min-width="210" />
        <el-table-column prop="claimant" label="盘点人" width="126" />
        <el-table-column label="进度" width="100"><template #default="{ row }">{{ row.counted }} / {{ row.item_count }}</template></el-table-column>
        <el-table-column label="状态" width="105"><template #default="{ row }">{{ groupStates[row.status] }}</template></el-table-column>
        <el-table-column label="操作" width="95" fixed="right"><template #default="{ row }">
          <el-button link type="primary" @click="selectedGroup = row; itemsOpen = true">明细</el-button>
        </template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="groupPage" :total="groupTotal" :page-size="10" layout="total, prev, pager, next" class="asset-pagination" @current-change="loadGroups" />
    </el-dialog>
    <el-dialog v-model="itemsOpen" :title="`第 ${selectedGroup?.attempt || 1} 轮盘点明细`" width="min(960px,96vw)" destroy-on-close>
      <AssetStocktakeItems v-if="selectedGroup" :key="selectedGroup.id" :query="queryItems">
        <template v-if="canCount && selectedGroup.status === 'APPROVED'" #action="{ row }">
          <el-button v-if="row.result === 'DAMAGED'" type="primary" link @click="openMaintenance(row)">发起维保</el-button>
        </template>
      </AssetStocktakeItems>
    </el-dialog>
  </section>
</template>
<script setup>
import { reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { hasAdminPermission } from '../../../store/auth'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import AssetStocktakeItems from '../components/AssetStocktakeItems.vue'
import AssetStocktakePublishFields from '../components/AssetStocktakePublishFields.vue'
import { useFacilityPage } from '../useFacilityPage'
import { assetStocktakes, assetStocktakeGroups, assetStocktakeItems, publishAssetStocktake } from '../api'
const route = useRoute()
const router = useRouter()
const organizationId = ref(typeof route.query.organizationId === 'string' ? route.query.organizationId : '')
const { filters, rows, page, size, total, loading, load, search, reset } =
  useFacilityPage(organizationId, assetStocktakes, { keyword: '', status: '' })
const canPublish = hasAdminPermission('facility:asset-lifecycle:review')
const canCount = hasAdminPermission('facility:asset:manage')
const taskStates = { SCHEDULED: '待发布', ACTIVE: '进行中', COMPLETED: '已完成', FAILED: '发布失败' }
const groupStates = { OPEN: '待领取', COUNTING: '盘点中', REVIEW: '待复核', RECOUNT: '待重盘', APPROVED: '已通过' }
const publishOpen = ref(false), publishing = ref(false), taskOpen = ref(false), itemsOpen = ref(false)
const form = reactive({})
const task = ref(null), selectedGroup = ref(null), groups = ref([]), groupTotal = ref(0), groupPage = ref(1)
const groupKeyword = ref(''), groupStatus = ref('')
const localTime = value => value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—'
watch(organizationId, () => { taskOpen.value = false; itemsOpen.value = false; publishOpen.value = false })
function openPublish() {
  Object.assign(form, { title: '', departmentId: '', venueId: '', publishAt: null })
  publishOpen.value = true
}
async function publish() {
  if (!form.title.trim()) return ElMessage.warning('请填写盘点名称')
  publishing.value = true
  try {
    await publishAssetStocktake({ ...form, organizationId: organizationId.value, publishAt: form.publishAt?.toISOString() })
    publishOpen.value = false
    ElMessage.success(form.publishAt && form.publishAt > new Date() ? '已设置定时发布' : '盘点任务已发布')
    await load()
  } finally { publishing.value = false }
}
let version = 0
async function loadGroups() {
  const request = ++version
  const id = task.value.id
  const { data } = await assetStocktakeGroups(id, { keyword: groupKeyword.value, status: groupStatus.value, page: groupPage.value - 1, size: 10 })
  if (request !== version || task.value.id !== id) return
  groups.value = data.content
  groupTotal.value = data.totalElements
}
function openTask(row) {
  task.value = row
  groups.value = []
  groupKeyword.value = ''
  groupStatus.value = ''
  groupPage.value = 1
  taskOpen.value = true
  loadGroups()
}
function openDifferences(stocktakeId = '') {
  return router.push({ name: 'admin-asset-stocktake-differences', query: { organizationId: organizationId.value, stocktakeId } })
}
function openMaintenance(row) {
  return router.push({ name: 'admin-asset-maintenance', query: {
    organizationId: organizationId.value, assetId: row.asset_id, assetLabel: `${row.asset_code} · ${row.asset_name}`, create: '1',
  } })
}
const queryItems = params => assetStocktakeItems(selectedGroup.value.id, params)
</script>
<style src="../assetPages.css"></style>
