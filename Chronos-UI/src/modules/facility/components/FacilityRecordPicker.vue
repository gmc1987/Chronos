<template>
  <el-select v-model="selected" :placeholder="placeholder" remote filterable clearable
    :remote-method="searchOptions" :loading="loading" style="width:100%" @visible-change="opened">
    <el-option v-for="item in options" :key="item.id" :value="item.id" :label="label(item)" />
    <template #footer>
      <el-pagination v-if="total > 10" layout="prev, pager, next" small :page-size="10"
        :current-page="page" :total="total" @current-change="changePage" />
    </template>
  </el-select>
</template>

<script setup>
import { ref, watch } from 'vue'
import { facilityAssetPage, materials } from '../api'

const props = defineProps({ organizationId: String, kind: { type: String, default: 'asset' }, placeholder: String, eligibleOnly: Boolean })
const selected = defineModel({ type: String, default: '' })
const options = ref([])
const rows = ref([])
const cached = ref(null)
const keyword = ref('')
const total = ref(0)
const page = ref(1)
const loading = ref(false)
let generation = 0

function label(item) {
  return props.kind === 'material' ? `${item.materialName}（${item.materialCode}）` : `${item.assetName}（${item.assetCode}）`
}
watch(selected, id => {
  cached.value = rows.value.find(item => item.id === id) ?? (cached.value?.id === id ? cached.value : null)
})
watch([rows, cached], () => {
  options.value = cached.value && !rows.value.some(item => item.id === cached.value.id)
    ? [cached.value, ...rows.value] : rows.value
})
watch(() => props.organizationId, () => {
  ++generation
  rows.value = []
  cached.value = null
  loading.value = false
  selected.value = ''
  keyword.value = ''
  page.value = 1
  total.value = 0
})
async function load() {
  if (!props.organizationId) return
  const version = ++generation
  loading.value = true
  try {
    const api = props.kind === 'material' ? materials : facilityAssetPage
    const { data } = await api({
      organizationId: props.organizationId, keyword: keyword.value, page: page.value - 1, size: 10, eligibleOnly: props.eligibleOnly || undefined,
    })
    if (version !== generation) return
    rows.value = data.content
    total.value = data.totalElements
  } finally {
    if (version === generation) loading.value = false
  }
}
function opened(value) { if (value && !rows.value.length) load() }
function searchOptions(text) { keyword.value = text; page.value = 1; load() }
function changePage(value) { page.value = value; load() }
</script>
