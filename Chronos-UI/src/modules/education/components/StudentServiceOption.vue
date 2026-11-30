<script setup>
import { ref, watch } from 'vue'
import { studentServiceOptions } from '../api/studentOperations'
const value = defineModel(String)
const props = defineProps({ schoolId: String, type: String, termId: String, classId: String, placeholder: String, disabled: Boolean })
const options = ref([])
const selected = ref(null)
const keyword = ref('')
const page = ref(0)
const total = ref(0)
const loading = ref(false)
const size = 15
let version = 0
async function query() {
  if (!props.schoolId || props.disabled) return
  const current = ++version
  loading.value = true
  try {
    const { data } = await studentServiceOptions({ schoolId: props.schoolId, type: props.type, termId: props.termId,
      classId: props.classId, keyword: keyword.value, page: page.value, size })
    if (current !== version) return
    options.value = data.content
    total.value = data.totalElements
  } finally { if (current === version) loading.value = false }
}
function search(text) { keyword.value = text; page.value = 0; query() }
function move(direction) { page.value += direction; query() }
function choose(id) { selected.value = options.value.find(item => item.id === id) || null }
watch(() => [props.schoolId,props.type,props.termId,props.classId], () => {
  version++
  options.value = []
  selected.value = null
  total.value = 0
  keyword.value = ''
  page.value = 0
  loading.value = false
})
</script>

<template>
  <el-select v-model="value" :placeholder="placeholder" filterable remote clearable :disabled="disabled"
    :remote-method="search" :loading="loading" style="width:100%" @visible-change="open => { if (open) search('') }" @change="choose">
    <el-option v-if="selected && !options.some(item => item.id === selected.id)" :key="selected.id" :value="selected.id" :label="selected.label" />
    <el-option v-for="item in options" :key="item.id" :value="item.id" :label="item.label" />
    <template v-if="total > size" #footer>
      <el-button size="small" :disabled="page === 0" @click.stop="move(-1)">上一页</el-button>
      <el-button size="small" :disabled="(page + 1) * size >= total" @click.stop="move(1)">下一页</el-button>
    </template>
  </el-select>
</template>
