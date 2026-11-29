<template>
  <el-input v-model="keyword" clearable placeholder="按资产编号、名称或存放地点筛选" style="width: min(320px, 100%); margin-bottom: 10px" />
  <el-table :data="visibleRows" row-key="assetCode" border>
    <el-table-column prop="assetCode" label="资产编号" min-width="140" />
    <el-table-column prop="assetName" label="资产名称" min-width="160" />
    <el-table-column label="资产类型" min-width="105">
      <template #default="{ row }">{{ assetDictionaryLabel(dictionary, 'category', row.category) }}</template>
    </el-table-column>
    <el-table-column label="资产状态" min-width="90">
      <template #default="{ row }">{{ assetDictionaryLabel(dictionary, 'status', row.status) }}</template>
    </el-table-column>
    <el-table-column label="资产来源" min-width="90">
      <template #default="{ row }">{{ assetDictionaryLabel(dictionary, 'source', row.source) }}</template>
    </el-table-column>
    <el-table-column label="存放地点" min-width="175"><template #default="{ row }">{{ assetLocationLabel(row) }}</template></el-table-column>
    <el-table-column label="操作" width="85" fixed="right">
      <template #default="{ row }">
        <el-button link type="primary" @click="selected = row">查看明细</el-button>
      </template>
    </el-table-column>
  </el-table>
  <el-pagination v-model:current-page="page" :page-size="pageSize" :total="filteredRows.length"
    layout="total, prev, pager, next" class="batch-pagination" />
  <el-dialog :model-value="!!selected" title="入库资产明细" width="min(820px, 94vw)"
    append-to-body @close="selected = null">
    <AssetRegistryDetails v-if="selected" :asset="selected" :dictionary="dictionary" :request-id="requestId" :embedded-image="images[selected.assetCode]" />
  </el-dialog>
</template>

<script setup>
import { assetLocationLabel } from '../assetRegistry'
import { computed, ref, watch } from 'vue'
import AssetRegistryDetails from './AssetRegistryDetails.vue'
import { assetDictionaryLabel } from '../assetRegistry'

const props = defineProps({
  rows: { type: Array, required: true },
  dictionary: { type: Object, required: true },
  images: { type: Object, default: () => ({}) },
  requestId: String,
})
const pageSize = 10
const page = ref(1)
const selected = ref(null)
const keyword = ref('')
const filteredRows = computed(() => {
  const search = keyword.value.trim().toLowerCase()
  return props.rows.filter(row => [row.assetCode, row.assetName, row.location].some(value => String(value ?? '').toLowerCase().includes(search)))
})
const visibleRows = computed(() => filteredRows.value.slice((page.value - 1) * pageSize, page.value * pageSize))
watch(keyword, () => { page.value = 1 })
watch(() => props.rows, () => {
  page.value = 1
  selected.value = null
  keyword.value = ''
})
</script>

<style scoped>
.batch-pagination { justify-content: flex-end; margin-top: 10px; }
</style>
