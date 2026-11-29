<template>
  <el-form inline class="asset-filters" @submit.prevent="search">
    <el-form-item label="关键词"><el-input v-model="keyword" clearable placeholder="资产编号、名称或备注" /></el-form-item>
    <el-form-item label="盘点结果">
      <el-select v-model="status" clearable style="width: 125px">
        <el-option v-for="(label, value) in results" :key="value" :value="value" :label="label" />
      </el-select>
    </el-form-item>
    <el-form-item><el-button type="primary" native-type="submit">查询</el-button></el-form-item>
  </el-form>
  <el-table v-loading="loading" :data="rows" border>
    <el-table-column prop="asset_code" label="资产编号" min-width="130" />
    <el-table-column prop="asset_name" label="资产名称" min-width="150" />
    <el-table-column label="盘点结果" width="105"><template #default="{ row }">{{ results[row.result || 'PENDING'] }}</template></el-table-column>
    <el-table-column label="登记方式" width="105"><template #default="{ row }">{{ row.result ? row.scan_confirmed ? '扫码' : '未找到登记' : '—' }}</template></el-table-column>
    <el-table-column prop="remark" label="备注" min-width="180" />
    <el-table-column prop="recorded_by" label="盘点人" min-width="110" />
    <el-table-column v-if="canMarkMissing || $slots.action" label="操作" width="110" fixed="right"><template #default="{ row }">
      <slot name="action" :row="row" />
      <el-button v-if="canMarkMissing && !row.result" link type="warning" @click="$emit('missing', row)">登记未找到</el-button>
    </template></el-table-column>
  </el-table>
  <el-pagination v-model:current-page="page" :total="total" :page-size="10" layout="total, prev, pager, next" class="asset-pagination" @current-change="load" />
</template>

<script setup>
import { ref, watch } from 'vue'
import { stocktakeResultLabels as results } from '../assetRegistry'
const props = defineProps({ query: { type: Function, required: true }, canMarkMissing: Boolean })
const emit = defineEmits(['ready', 'missing'])
const keyword = ref(''), status = ref(''), page = ref(1), total = ref(0), rows = ref([]), loading = ref(false)
let generation = 0
let filters = {}
async function load() {
  const version = ++generation
  loading.value = true
  try {
    const { data } = await props.query({ ...filters, page: page.value - 1, size: 10 })
    if (version !== generation) return
    rows.value = data.content
    total.value = data.totalElements
    emit('ready', true)
  } catch {
    if (version === generation) emit('ready', false)
  } finally {
    if (version === generation) loading.value = false
  }
}
function search() {
  filters = { keyword: keyword.value, status: status.value }
  page.value = 1
  load()
}
watch(() => props.query, search, { immediate: true })
</script>
