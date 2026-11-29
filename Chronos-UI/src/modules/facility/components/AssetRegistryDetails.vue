<template>
  <el-descriptions :column="2" border>
    <el-descriptions-item v-if="qrPng" label="资产二维码" :span="2">
      <img class="asset-qr" :src="`data:image/png;base64,${qrPng}`" :alt="`${asset.assetCode} 二维码`" width="160" height="160" />
    </el-descriptions-item>
    <el-descriptions-item v-for="field in assetFields" :key="field.key" :label="field.label">
      {{ field.key === 'location' ? assetLocationLabel(asset) : assetDictionaryLabel(dictionary, field.key, asset[field.key]) }}
    </el-descriptions-item>
    <el-descriptions-item v-if="asset.lastStocktakeResult" label="最近盘点结果">
      {{ stocktakeResultLabels[asset.lastStocktakeResult] }}
    </el-descriptions-item>
    <el-descriptions-item v-for="field in assetDetailFields" :key="field.key" :label="field.label">
      {{ formatValue(asset.details?.[field.key]) }}
    </el-descriptions-item>
    <el-descriptions-item v-if="asset.id || imagePath || embeddedImage" label="资产图片" :span="2">
      <AssetImagePreview :path="imagePath" :embedded="embeddedImage" />
    </el-descriptions-item>
    <el-descriptions-item v-if="asset.qrToken" label="二维码令牌">
      {{ asset.qrToken }}
    </el-descriptions-item>
  </el-descriptions>
</template>

<script setup>
import { computed } from 'vue'
import AssetImagePreview from './AssetImagePreview.vue'
import { assetImagePath, acquisitionImagePath } from '../api'
import { assetDictionaryLabel, assetLocationLabel, stocktakeResultLabels, assetDetailFields, assetFields } from '../assetRegistry'

const props = defineProps({
  asset: { type: Object, required: true }, dictionary: { type: Object, required: true },
  qrPng: String, requestId: String, embeddedImage: Object,
})
const imagePath = computed(() => {
  const imageId = props.asset.details?.imageFileId
  if (!imageId) return ''
  if (props.requestId) return acquisitionImagePath(props.requestId, imageId)
  return props.asset.id ? assetImagePath(props.asset.id, imageId) : ''
})
const formatValue = value => {
  if (value == null || value === '') return '—'
  return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T/.test(value)
    ? value.replace('T', ' ')
    : value
}
</script>

<style scoped>
.asset-qr { display: block; max-width: 100%; height: auto; }
</style>
