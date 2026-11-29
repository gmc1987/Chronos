<template>
  <el-select v-model="selected" :clearable="clearable" filterable remote
    :disabled="disabled || !organizationId" :loading="loading" :placeholder="placeholder"
    :remote-method="search" @visible-change="open">
    <el-option v-for="item in options" :key="item.id" :label="item.code ? `${item.name}（${item.code}）` : item.name" :value="item.id" />
    <template #footer>
      <el-pagination v-if="total > 10" small :page-size="10" :current-page="page" :total="total"
        layout="prev, pager, next" @current-change="changePage" />
    </template>
  </el-select>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { assetDirectoryOptions } from '../api'

const props = defineProps({
  organizationId: String, kind: String, departmentId: String, positionId: String, label: String, placeholder: String, disabled: Boolean, clearable: { type: Boolean, default: true },
})
const selected = defineModel(String)
const rows = ref([])
const retained = ref(selected.value ? { id: selected.value, name: props.label || selected.value } : null)
const loading = ref(false)
const total = ref(0)
const page = ref(1)
const keyword = ref('')
let version = 0

const options = computed(() => {
  const pinned = retained.value
  return pinned && !rows.value.some(item => item.id === pinned.id) ? [pinned, ...rows.value] : rows.value
})
watch(selected, id => {
  retained.value = rows.value.find(row => row.id === id) || (retained.value?.id === id ? retained.value : null)
})
watch(() => [props.organizationId, props.departmentId, props.positionId], () => {
  ++version
  rows.value = []
  total.value = 0
  loading.value = false
  keyword.value = ''
  page.value = 1
})

async function load() {
  if (!props.organizationId) return
  const request = ++version
  loading.value = true
  try {
    const { data } = await assetDirectoryOptions({
      organizationId: props.organizationId, kind: props.kind,
      departmentId: props.departmentId, positionId: props.positionId,
      keyword: keyword.value, page: page.value - 1, size: 10,
    })
    if (request !== version) return
    rows.value = data.content
    total.value = data.totalElements
  } catch {
    // The shared client displays server errors.
  } finally {
    if (request === version) loading.value = false
  }
}
function open(visible) { if (visible) load() }
function search(value) { keyword.value = value; page.value = 1; load() }
function changePage(value) { page.value = value; load() }
</script>
