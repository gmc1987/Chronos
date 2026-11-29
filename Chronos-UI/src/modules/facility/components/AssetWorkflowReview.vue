<template>
  <el-card v-loading="loading" shadow="never">
    <template #header><strong>资产申请明细</strong></template>
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <template v-else-if="request">
      <el-descriptions :column="1" border>
        <el-descriptions-item v-if="request.details?.batch?.length" label="入库数量">
          {{ request.details.batch.length }} 条
        </el-descriptions-item>
        <el-descriptions-item v-if="request.assetSummary" label="资产">
          {{ request.assetSummary.assetName }}（{{ request.assetSummary.assetCode }}）
        </el-descriptions-item>
        <el-descriptions-item v-if="request.assetSummary" label="存放地点">{{ request.assetSummary.location }}</el-descriptions-item>
        <el-descriptions-item v-if="request.details?.destinationLocation" label="调入位置">{{ request.details.destinationLocation }}</el-descriptions-item>
        <template v-if="request.details?.issue">
          <el-descriptions-item label="领用部门">{{ request.details.issue.departmentName }}</el-descriptions-item>
          <el-descriptions-item label="领用人">{{ request.details.issue.employeeName }}</el-descriptions-item>
          <el-descriptions-item label="出库后存放地点">{{ request.details.issue.location }}</el-descriptions-item>
          <el-descriptions-item v-if="request.details.issue.locationRemark" label="位置备注">{{ request.details.issue.locationRemark }}</el-descriptions-item>
        </template>
      </el-descriptions>
      <AssetAcquisitionBatch v-if="request.details?.batch?.length" :rows="request.details.batch"
        :dictionary="dictionary" :request-id="request.id" />
      <AssetRegistryDetails v-else-if="request.details?.asset" :asset="request.details.asset"
        :dictionary="dictionary" :request-id="request.id" />
    </template>
  </el-card>
</template>

<script setup>
import { ref, watch } from 'vue'
import { assetLifecycleDetail } from '../api'
import { loadAssetDictionaries } from '../assetRegistry'
import AssetAcquisitionBatch from './AssetAcquisitionBatch.vue'
import AssetRegistryDetails from './AssetRegistryDetails.vue'

const props = defineProps({ requestId: { type: String, required: true } })
const emit = defineEmits(['ready'])
const loading = ref(false)
const request = ref(null)
const dictionary = ref({})
const error = ref('')

watch(() => props.requestId, async (id, _, onCleanup) => {
  let active = true
  onCleanup(() => { active = false })
  emit('ready', false)
  loading.value = true
  request.value = null
  error.value = ''
  try {
    const { data } = await assetLifecycleDetail(id)
    if (!active) return
    if (data.details?.asset || data.details?.batch?.length) {
      const labels = await loadAssetDictionaries()
      if (!active) return
      dictionary.value = labels
    }
    request.value = data
    emit('ready', true)
  } catch (failure) {
    if (active) error.value = failure.message || '无法读取本次资产申请'
  } finally {
    if (active) loading.value = false
  }
}, { immediate: true })
</script>
