<template>
  <div class="registry-fields">
    <el-form-item class="wide" label="存放场地">
      <AssetDirectoryPicker v-model="asset.details.venueId" :organization-id="asset.organizationId" kind="VENUE" :clearable="false"
        :label="asset.venuePath || asset.location" placeholder="按场地编码、名称或完整位置搜索" />
      <span v-if="!asset.details.venueId && asset.location">原地点 {{ asset.location }}（地点待确认）</span>
    </el-form-item>
    <el-form-item label="所属部门">
      <AssetDirectoryPicker v-model="asset.details.departmentId" :organization-id="asset.organizationId"
        kind="DEPARTMENT" :label="asset.details.departmentName" :placeholder="directoryHint(asset.details.departmentName, '请选择部门')"
        @change="clearEmployee" />
    </el-form-item>
    <el-form-item label="职位">
      <AssetDirectoryPicker v-model="asset.details.custodianPositionId" :organization-id="asset.organizationId"
        kind="POSITION" :label="asset.details.custodianPosition" :placeholder="directoryHint(asset.details.custodianPosition, '请选择职位')"
        @change="clearEmployee" />
    </el-form-item>
    <el-form-item label="责任人">
      <AssetDirectoryPicker v-model="asset.details.custodianEmployeeId" :organization-id="asset.organizationId"
        kind="EMPLOYEE" :label="asset.details.custodianName" :department-id="asset.details.departmentId"
        :position-id="asset.details.custodianPositionId" :placeholder="directoryHint(asset.details.custodianName, '请选择责任人')" />
    </el-form-item>
    <el-form-item class="wide" label="资产图片">
      <div class="image-editor">
        <AssetImagePreview v-if="selectedImage || asset.details.imageFileId" :local-file="selectedImage"
          :path="asset.details.imageFileId ? assetImagePath(asset.id, asset.details.imageFileId) : undefined" />
        <label class="el-button">
          {{ selectedImage || asset.details.imageFileId ? '更换图片' : '选择图片' }}
          <input class="image-input" type="file" aria-label="资产图片文件" accept=".png,.jpg,.jpeg" @change="selectImage" />
        </label>
        <span>PNG 或 JPEG，不超过 5 MB</span>
      </div>
    </el-form-item>
    <el-form-item v-for="field in fields" :key="field.key" :label="field.label"
      :required="field.required" :class="{ wide: field.type === 'textarea' }">
      <el-select v-if="assetDictionaries[field.key]" v-model="field.values[field.key]" filterable>
        <el-option v-for="item in dictionary[field.key]" :key="item.dictValue" :label="item.dictName" :value="item.dictValue" />
      </el-select>
      <el-date-picker v-else-if="dateFormats[field.type]" v-model="field.values[field.key]"
        :type="field.type" :value-format="dateFormats[field.type]" />
      <el-input-number v-else-if="field.type === 'number'" v-model="field.values[field.key]"
        :precision="field.precision" :min="0" :max="field.max" :controls="false" />
      <el-input v-else v-model="field.values[field.key]" :maxlength="field.size" :type="field.type || 'text'" />
    </el-form-item>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { ElMessage } from 'element-plus'
import AssetDirectoryPicker from './AssetDirectoryPicker.vue'
import AssetImagePreview from './AssetImagePreview.vue'
import { assetImagePath } from '../api'
import { assetDictionaries, assetDetailFields, assetFields } from '../assetRegistry'

const props = defineProps({ asset: { type: Object, required: true }, dictionary: { type: Object, required: true } })
const selectedImage = defineModel('image', { type: File, default: null })
const directoryFields = new Set(['departmentName', 'custodianName', 'custodianPosition'])
const directoryHint = (name, fallback) => name ? `原档案：${name}` : fallback
function clearEmployee() { props.asset.details.custodianEmployeeId = null }
function selectImage(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file) return
  if (!/\.(png|jpe?g)$/i.test(file.name) || file.size === 0 || file.size > 5 * 1024 * 1024) {
    ElMessage.warning('请选择不超过 5 MB 的 PNG 或 JPEG 图片')
    return
  }
  selectedImage.value = file
}

const dateFormats = { date: 'YYYY-MM-DD', datetime: 'YYYY-MM-DDTHH:mm:ss' }
const fields = computed(() => [
  ...assetFields.filter(field => field.key !== 'location').map(field => ({ ...field, values: props.asset })),
  ...assetDetailFields.filter(field => !directoryFields.has(field.key)).map(field => ({ ...field, values: props.asset.details })),
])
</script>

<style scoped>
.registry-fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 14px; }
.wide { grid-column: 1 / -1; }
.image-editor { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.image-input { position: absolute; width: 1px; height: 1px; opacity: 0; }
.image-editor label:focus-within { outline: 2px solid var(--el-color-primary); }
.registry-fields :deep(.el-select), .registry-fields :deep(.el-date-editor), .registry-fields :deep(.el-input-number) { width: 100%; }
@media (max-width: 760px) { .registry-fields { grid-template-columns: minmax(0, 1fr); } }
</style>
