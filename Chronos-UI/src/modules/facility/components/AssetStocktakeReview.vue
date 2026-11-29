<template>
  <el-card shadow="never" class="form-card">
    <template #header><strong>本轮盘点结果</strong></template>
    <el-descriptions v-if="detail" :column="2" border>
      <el-descriptions-item label="盘点任务">{{ detail.title }}</el-descriptions-item>
      <el-descriptions-item label="范围">{{ detail.department_name || '未分部门' }} · {{ detail.location }}</el-descriptions-item>
      <el-descriptions-item label="盘点人">{{ detail.submitted_by }}</el-descriptions-item>
      <el-descriptions-item label="轮次">{{ detail.attempt }}</el-descriptions-item>
      <el-descriptions-item v-if="detail.opinion" label="复核意见">{{ detail.opinion }}</el-descriptions-item>
    </el-descriptions>
    <AssetStocktakeItems v-if="detail" :query="query" @ready="$emit('ready', $event)" />
  </el-card>
</template>
<script setup>
import { ref, watch } from 'vue'
import { stocktakeReview, stocktakeReviewItems } from '../api'
import AssetStocktakeItems from './AssetStocktakeItems.vue'
const props = defineProps({ reviewId: { type: String, required: true } })
const emit = defineEmits(['ready'])
const detail = ref(null)
const query = params => stocktakeReviewItems(props.reviewId, params)
watch(() => props.reviewId, async (id, _, onCleanup) => {
  let current = true
  onCleanup(() => { current = false })
  detail.value = null
  emit('ready', false)
  try {
    const { data } = await stocktakeReview(id)
    if (current) detail.value = data
  } catch { /* The shared client displays errors. */ }
}, { immediate: true })
</script>
