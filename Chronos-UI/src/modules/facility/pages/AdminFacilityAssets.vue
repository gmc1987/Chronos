<template>
  <section class="asset-page">
    <h2>资产台账</h2>
    <el-form inline @submit.prevent="searchAssets" class="asset-filters">
      <el-form-item label="所属机构"><OrganizationSelect ref="organizationSelect" v-model="organizationId" context-key="asset-management" /></el-form-item>
      <el-form-item label="关键词"><el-input v-model="filters.keyword" clearable placeholder="编号、名称、位置、责任人" /></el-form-item>
      <el-form-item v-for="field in dictionaryColumns" :key="field.key" :label="field.label">
        <el-select v-model="filters[field.key]" clearable filterable>
          <el-option v-for="item in dictionary[field.key]" :key="item.dictValue" :label="item.dictName" :value="item.dictValue" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">查询</el-button>
        <el-button @click="resetAssets">重置</el-button>
      </el-form-item>
    </el-form>
    <div class="asset-actions asset-registry-actions">
      <el-button :disabled="!organizationId" :loading="exporting" @click="exportAssets">导出查询结果</el-button>
      <el-button :disabled="!selection.length" @click="preparePrint(selection)">批量打印</el-button>
      <template v-if="canManage">
        <el-button :disabled="!selection.length" @click="statusDialog = true">批量改状态</el-button>
        <el-button type="danger" plain :disabled="!selection.length" @click="removeAssets(selection)">批量删除</el-button>
        <el-button v-if="canRequestIntake" type="primary" @click="router.push({ name: 'admin-asset-requests' })">批量入库</el-button>
      </template>
    </div>

    <el-table ref="table" v-loading="loading" :data="rows" row-key="id" border style="width:100%" @selection-change="selection = $event">
      <el-table-column type="selection" width="45" :reserve-selection="true" />
      <el-table-column prop="assetCode" label="资产编号" min-width="135" />
      <el-table-column prop="assetName" label="资产名称" min-width="160" />
      <el-table-column v-for="field in dictionaryColumns" :key="field.key" :label="field.label" min-width="100">
        <template #default="{ row }">{{ assetDictionaryLabel(dictionary, field.key, row[field.key]) }}</template>
      </el-table-column>
      <el-table-column label="所属机构" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ organizationName(row.organizationId) }}</template>
      </el-table-column>
      <el-table-column v-for="column in registryColumns" :key="column.key" :label="column.label"
        :min-width="column.width" show-overflow-tooltip>
        <template #default="{ row }">{{ registryValue(row, column) }}</template>
      </el-table-column>
      <el-table-column label="资产图片" width="94" align="center">
        <template #default="{ row }">
          <AssetImagePreview v-if="row.details?.imageFileId" thumbnail :path="assetImagePath(row.id, row.details.imageFileId)" />
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" :width="canManage ? 252 : 160" fixed="right">
        <template #default="{ row }">
          <div class="asset-row-actions">
            <el-button link type="primary" @click="viewAsset(row)">查看卡片</el-button>
            <el-button v-if="canManage" link type="primary" @click="editAsset(row)">编辑</el-button>
            <el-button link type="primary" @click="preparePrint([row])">打印卡片</el-button>
            <el-button v-if="canManage" link type="danger" @click="removeAssets([row])">删除</el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10, 20, 50, 100]"
      :total="total" layout="total, sizes, prev, pager, next" class="asset-pagination" />

    <el-dialog v-model="editDialog" title="编辑资产" width="min(860px, 94vw)" destroy-on-close>
      <el-form v-if="editing" label-width="135px"><AssetRegistryFields v-model:image="editingImage" :asset="editing" :dictionary="dictionary" /></el-form>
      <template #footer>
        <el-button @click="editDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveAsset">保存</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="detailDialog" title="资产卡片" width="min(820px, 94vw)" destroy-on-close>
      <div v-loading="loadingCard">
        <AssetRegistryDetails v-if="selectedAsset" :asset="selectedAsset" :dictionary="dictionary" :qr-png="cardQrPng" />
      </div>
      <template #footer>
        <template v-if="selectedAsset">
          <el-button @click="openMaintenance(selectedAsset)">维保履历</el-button>
          <el-button v-if="canManage" @click="openMaintenance(selectedAsset, true)">发起维保</el-button>
          <el-button @click="preparePrint([selectedAsset])">打印卡片</el-button>
        </template>
      </template>
    </el-dialog>
    <el-dialog v-model="statusDialog" title="批量改状态" width="400px" @closed="targetStatus = ''">
      <p>已选 {{ selection.length }} 条资产</p>
      <el-select v-model="targetStatus" placeholder="选择目标状态">
        <el-option v-for="item in dictionary.status" :key="item.dictValue" :value="item.dictValue" :label="item.dictName" />
      </el-select>
      <template #footer>
        <el-button @click="statusDialog = false">取消</el-button>
        <el-button type="primary" :disabled="!targetStatus || !selection.length" :loading="saving" @click="applyStatus">确认修改</el-button>
      </template>
    </el-dialog>
    <AssetPrintCards :visible="printDialog" :cards="printRows" :dictionary="dictionary" @close="printDialog = false" />
  </section>
</template>

<script setup>
import { ElMessage, ElMessageBox } from 'element-plus'
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import { getDeliveryContext, hasAdminPermission } from '../../../store/auth'
import AssetRegistryFields from '../components/AssetRegistryFields.vue'
import AssetRegistryDetails from '../components/AssetRegistryDetails.vue'
import AssetPrintCards from '../components/AssetPrintCards.vue'
import AssetImagePreview from '../components/AssetImagePreview.vue'
import { assetDictionaries, assetDictionaryLabel, assetLocationLabel, stocktakeResultLabels, assetDetailFields, assetFields, loadAssetDictionaries } from '../assetRegistry'
import { dateTime } from '../labels'
import { useFacilityPage } from '../useFacilityPage'
import {
  assetImagePath, changeFacilityAssetStatus, deleteFacilityAssets, editAssetWithImage, facilityAssetExport, facilityAssetPage,
  printFacilityAssetCards, updateFacilityAsset,
} from '../api'

const router = useRouter()
const delivery = getDeliveryContext()
const canRequestIntake = delivery.mode !== 'customer' || delivery.modules?.includes('ASSET_MANAGEMENT')
const canManage = hasAdminPermission('facility:asset:manage')
const organizationId = ref('')
const organizationSelect = ref(null)
const dictionary = ref({})
const dictionaryColumns = assetFields.filter(field => assetDictionaries[field.key])
const registryColumns = [
  ...assetFields.filter(field => ['serialNumber', 'location'].includes(field.key))
    .map(field => ({ ...field, width: 155 })),
  ...assetDetailFields.filter(field => field.key !== 'legacySourceId')
    .map(field => ({
      ...field, detail: true,
      width: field.type === 'datetime' ? 180 : field.key === 'remark' ? 210 : 120,
    })),
  ...assetFields.filter(field => field.type === 'date').map(field => ({ ...field, width: 120 })),
  { key: 'lastStocktakeResult', label: '最近盘点结果', width: 130 },
  { key: 'lastStocktakeAt', label: '最近盘点时间', type: 'datetime', width: 170 },
  { key: 'nextMaintenanceDate', label: '下次保养日期', width: 130 },
  { key: 'createBy', label: '建档人', width: 130 },
  { key: 'createTime', label: '建档时间', type: 'datetime', width: 170 },
  { key: 'lastUpdateBy', label: '最后更新人', width: 130 },
  { key: 'lastUpdateTime', label: '最后更新时间', type: 'datetime', width: 170 },
]
const amount = new Intl.NumberFormat('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const stocktakeTime = new Intl.DateTimeFormat('sv-SE', { dateStyle: 'short', timeStyle: 'medium' })
const { filters, applied, rows, page, size, total, loading, load, search, reset } =
  useFacilityPage(organizationId, facilityAssetPage, { keyword: '', category: '', status: '', source: '' })
const table = ref(null)
const selection = ref([])
const selectedAsset = ref(null)
const cardQrPng = ref('')
const loadingCard = ref(false)
let cardRequest = 0
const editing = ref(null)
const editingImage = ref(null)
const detailDialog = ref(false)
const editDialog = ref(false)
const statusDialog = ref(false)
const printDialog = ref(false)
const printRows = ref([])
const targetStatus = ref('')
const exporting = ref(false)
const saving = ref(false)

onMounted(async () => {
  dictionary.value = await loadAssetDictionaries()
})
function organizationName(id) {
  const organization = organizationSelect.value?.options?.find(item => item.id === id)
  return organization?.organizationName || organization?.shortName || '—'
}

function registryValue(row, column) {
  if (column.key === 'lastStocktakeResult') return stocktakeResultLabels[row.lastStocktakeResult] || '—'
  if (column.key === 'location') return assetLocationLabel(row)
  const value = column.detail ? row.details?.[column.key] : row[column.key]
  if (value == null || value === '') return '—'
  if (column.key === 'lastStocktakeAt') return stocktakeTime.format(new Date(value))
  if (column.type === 'datetime') return dateTime(value)
  if (column.key === 'assetValue') return amount.format(value)
  return value
}

function clearSelection() {
  table.value?.clearSelection()
  selection.value = []
}
function searchAssets() { clearSelection(); return search() }
function resetAssets() { clearSelection(); return reset() }

async function viewAsset(asset) {
  const request = ++cardRequest
  const organization = organizationId.value
  selectedAsset.value = asset
  cardQrPng.value = ''
  loadingCard.value = true
  detailDialog.value = true
  try {
    const { data } = await printFacilityAssetCards(organization, [asset.id])
    if (request === cardRequest && detailDialog.value && organization === organizationId.value) {
      cardQrPng.value = data[0].qrPng
    }
  } catch {
    // The shared client displays server errors.
  } finally {
    if (request === cardRequest) loadingCard.value = false
  }
}

function openMaintenance(asset, start = false) {
  return router.push({ name: 'admin-asset-maintenance', query: {
    organizationId: asset.organizationId, assetId: asset.id, assetLabel: `${asset.assetCode} · ${asset.assetName}`,
    ...(start ? { create: '1' } : {}),
  } })
}

function editAsset(asset) {
  editingImage.value = null
  editing.value = { ...asset, details: { ...asset.details } }
  editDialog.value = true
}

async function saveAsset() {
  saving.value = true
  try {
    if (editingImage.value) await editAssetWithImage(editing.value.id, editing.value, editingImage.value)
    else await updateFacilityAsset(editing.value.id, editing.value)
    editDialog.value = false
    ElMessage.success('资产已更新')
    await load()
  } finally {
    saving.value = false
  }
}

async function exportAssets() {
  exporting.value = true
  try {
    const blob = await facilityAssetExport({ organizationId: organizationId.value, ...applied.value })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = '资产台账.csv'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } finally {
    exporting.value = false
  }
}

async function preparePrint(assets) {
  const organization = organizationId.value
  const { data } = await printFacilityAssetCards(organization, assets.map(asset => asset.id))
  if (organization !== organizationId.value) return
  printRows.value = data
  printDialog.value = true
}

async function removeAssets(assets) {
  const organization = organizationId.value
  const ids = assets.map(asset => asset.id)
  try {
    await ElMessageBox.confirm(`删除 ${ids.length} 条资产？审批和保养等历史记录会保留。`, '删除资产', {
      type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消',
    })
  } catch {
    return
  }
  if (organization !== organizationId.value) return
  await deleteFacilityAssets(organization, ids)
  ElMessage.success('资产已删除')
  clearSelection()
  await load()
}

async function applyStatus() {
  saving.value = true
  try {
    const { data } = await changeFacilityAssetStatus(organizationId.value, {
      ids: selection.value.map(asset => asset.id), status: targetStatus.value,
    })
    statusDialog.value = false
    clearSelection()
    ElMessage.success(`已修改 ${data} 条资产`)
    await load()
  } finally {
    saving.value = false
  }
}

watch(organizationId, () => {
  clearSelection()
  editDialog.value = detailDialog.value = statusDialog.value = printDialog.value = false
})
</script>

<style src="../assetPages.css"></style>
