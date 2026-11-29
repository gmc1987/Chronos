<template>
  <section class="asset-page intake-page">
    <h2>拍照批量入库</h2>
    <el-result v-if="requestId" icon="success" title="已提交入库审核" sub-title="审核通过后为每件资产生成卡片。">
      <template #extra><el-button @click="reset">发起下一批入库</el-button></template>
    </el-result>
    <el-form v-else label-position="top" :disabled="saving" @submit.prevent="submit">
      <el-form-item label="机构" required><OrganizationSelect v-model="form.organizationId" /></el-form-item>
      <el-form-item label="资产名称" required><el-input v-model="form.assetName" maxlength="180" /></el-form-item>
      <el-form-item label="资产类型" required>
        <el-select v-model="form.category">
          <el-option v-for="item in dictionary.category" :key="item.dictValue" :label="item.dictName" :value="item.dictValue" />
        </el-select>
      </el-form-item>
      <el-form-item label="资产来源" required>
        <el-select v-model="form.source">
          <el-option v-for="item in dictionary.source" :key="item.dictValue" :label="item.dictName" :value="item.dictValue" />
        </el-select>
      </el-form-item>
      <el-form-item label="存放场地" required>
        <AssetDirectoryPicker v-model="form.venueId" :organization-id="form.organizationId" kind="VENUE" />
      </el-form-item>
      <el-form-item label="资产数量" required><el-input-number v-model="form.quantity" :min="1" :max="50" :precision="0" /></el-form-item>
      <el-form-item label="入库说明" required><el-input v-model="form.reason" type="textarea" maxlength="2000" /></el-form-item>
      <el-form-item label="资产照片" required>
        <input aria-label="资产照片" type="file" accept="image/jpeg,image/png" capture="environment" :disabled="saving"
          @change="photo = $event.target.files?.[0] || null" />
      </el-form-item>
      <el-button native-type="submit" type="primary" :loading="saving" :disabled="!ready">提交入库审核</el-button>
    </el-form>
  </section>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import AssetDirectoryPicker from '../components/AssetDirectoryPicker.vue'
import { submitMobileAssetIntake } from '../api'
import { loadAssetDictionaries } from '../assetRegistry'
import '../assetPages.css'

const dictionary = ref({}), saving = ref(false), photo = ref(null), requestId = ref('')
const empty = { assetName: '', category: '', source: '', venueId: '', quantity: 1, reason: '' }
const form = reactive({ organizationId: '', ...empty })
let clientKey = ''
const ready = computed(() => form.organizationId && form.assetName.trim() && form.category && form.source
  && form.venueId && form.quantity && form.reason.trim() && photo.value)
watch(() => form.organizationId, () => { form.venueId = '' })

function reset() {
  Object.assign(form, empty)
  clientKey = ''
  photo.value = null
  requestId.value = ''
}

async function submit() {
  if (!ready.value || saving.value || requestId.value) return
  if (photo.value.size > 5 * 1024 * 1024) {
    ElMessage.warning('请选择不超过 5 MB 的 PNG 或 JPEG 图片')
    return
  }
  if (!clientKey) {
    const bytes = crypto.getRandomValues(new Uint8Array(16))
    bytes[6] = (bytes[6] & 15) | 64
    bytes[8] = (bytes[8] & 63) | 128
    clientKey = [bytes.slice(0, 4), bytes.slice(4, 6), bytes.slice(6, 8), bytes.slice(8, 10), bytes.slice(10)]
      .map(part => Array.from(part, value => value.toString(16).padStart(2, '0')).join('')).join('-')
  }
  saving.value = true
  try {
    const { data } = await submitMobileAssetIntake({ ...form, clientKey }, photo.value)
    requestId.value = data
  } finally { saving.value = false }
}

onMounted(async () => { dictionary.value = await loadAssetDictionaries() })
</script>

<style scoped>
.intake-page { max-width: 640px; margin-inline: auto; }
</style>
