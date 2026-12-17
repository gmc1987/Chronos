<template>
  <section class="asset-page statistics-page">
    <header class="statistics-toolbar">
      <h2>资产统计看板</h2>
      <el-button type="primary" :loading="exporting" @click="exportWorkbook">导出 Excel</el-button>
    </header>
    <div class="statistics-main">
      <el-form inline class="asset-filters" @submit.prevent="search">
        <el-form-item label="机构">
          <OrganizationSelect v-model="organizationId" clearable placeholder="授权范围内全部机构" />
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="filters.keyword" clearable placeholder="资产编号、名称或场地" />
        </el-form-item>
        <el-form-item v-for="(label, key) in dictionaryFields" :key="key" :label="label">
          <el-select v-model="filters[key]" clearable>
            <el-option v-for="item in dictionary[key]" :key="item.dictValue" :label="item.dictName" :value="item.dictValue" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
          <el-button @click="reset">重置条件</el-button>
        </el-form-item>
      </el-form>
      <div class="statistics-cards">
        <el-card v-for="(label, key) in cards" :key="key" shadow="never">
          <el-statistic :title="label" :value="Number(totals[key] || 0)" :precision="key === 'asset_value' ? 2 : 0" />
        </el-card>
      </div>
      <div class="statistics-charts">
        <div v-for="pair in chartPairs" :key="pair[0].key" class="statistics-chart-pair">
          <AssetStatisticsDrill v-for="dimension in pair" :key="dimension.key"
            :class="'distribution-' + dimension.type"
            :dimension="dimension.key" :dimensions="dimensions" :title="dimension.title"
            :filters="chartFilters" :dictionary="dictionary" @totals="updateTotals(dimension.key, $event)"
            @metric-change="chartMetrics[dimension.key] = $event" />
        </div>
      </div>
    </div>
    <Teleport to=".admin-root" defer>
      <el-button
        v-show="pageActive && !assistantOpen"
        class="statistics-assistant-trigger"
        type="primary"
        circle
        title="打开统计助手"
        aria-label="打开统计助手"
        aria-controls="asset-statistics-assistant"
        :aria-expanded="assistantOpen"
        @click="assistantOpen = true"
      ><span class="assistant-robot-icon" aria-hidden="true" /></el-button>
      <aside v-show="pageActive && assistantOpen" id="asset-statistics-assistant" class="statistics-assistant" aria-label="资产统计分析助手">
        <AssetAnalysisAssistant :organization-id="organizationId" :dictionary="dictionary">
          <template #actions><el-button text size="small" @click="assistantOpen = false">收起</el-button></template>
        </AssetAnalysisAssistant>
      </aside>
    </Teleport>
  </section>
</template>

<script setup>
import { computed, onActivated, onDeactivated, onMounted, reactive, ref } from 'vue'
import OrganizationSelect from '../../../components/OrganizationSelect.vue'
import AssetAnalysisAssistant from '../components/AssetAnalysisAssistant.vue'
import AssetStatisticsDrill from '../components/AssetStatisticsDrill.vue'
import { exportAssetStatistics } from '../api'
import { loadAssetDictionaries } from '../assetRegistry'
import '../assetPages.css'

const dictionaryFields = { category: '资产类型', source: '资产来源', status: '资产状态' }
const dimensions = { SCHOOL: '学校', DEPARTMENT: '部门', VENUE: '存放场地', CATEGORY: '资产类型', SOURCE: '资产来源', STATUS: '资产状态' }
const chartPairs = [
  [{ key: 'DEPARTMENT', title: '各部门资产分布', type: 'bar' }, { key: 'STATUS', title: '资产状态分布', type: 'ring' }],
  [{ key: 'SCHOOL', title: '各学校资产分布', type: 'bar' }, { key: 'CATEGORY', title: '资产类型分布', type: 'ring' }],
  [{ key: 'VENUE', title: '各存放场地资产分布', type: 'bar' }, { key: 'SOURCE', title: '资产来源分布', type: 'ring' }],
]
const cards = {
  asset_count: '资产总数', asset_value: '资产原值（元）', in_service: '在用', in_repair: '维保中', retired: '已报废',
  location_unconfirmed: '地点待确认', never_counted: '从未盘点', last_count_missing: '最近盘点未找到', open_difference_assets: '差异待处置',
}
const defaults = { keyword: '', category: '', source: '', status: '' }
const filters = reactive({ ...defaults })
const organizationId = ref('')
const assistantOpen = ref(false)
const pageActive = ref(true)
onActivated(() => { pageActive.value = true })
onDeactivated(() => { pageActive.value = false })
const exporting = ref(false)
const chartMetrics = reactive({})
const dictionary = ref({}), totals = ref({})
const appliedFilters = ref({ ...defaults })
const chartFilters = computed(() => ({ ...appliedFilters.value, organizationId: organizationId.value || undefined }))

function updateTotals(dimension, data) {
  if (dimension === 'SCHOOL') totals.value = data
}

function search() {
  appliedFilters.value = { ...filters }
}

function reset() {
  Object.assign(filters, defaults)
  search()
}

async function exportWorkbook() {
  exporting.value = true
  try {
    const valueDimensions = Object.keys(chartMetrics).filter(key => chartMetrics[key] === 'ASSET_VALUE').join(',')
    const file = await exportAssetStatistics({ ...chartFilters.value, valueDimensions })
    const url = URL.createObjectURL(file)
    const link = document.createElement('a')
    link.href = url
    link.download = '资产统计看板.xlsx'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } finally {
    exporting.value = false
  }
}

onMounted(async () => {
  dictionary.value = await loadAssetDictionaries()
})
</script>

<style scoped>
.statistics-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 16px;
  margin-bottom: 18px;
}
.statistics-toolbar h2 { margin: 0; }
.statistics-main {
  min-width: 0;
  container-type: inline-size;
}
.statistics-assistant,
.statistics-assistant-trigger {
  position: fixed;
  right: 16px;
  bottom: 16px;
  z-index: 110;
}
.statistics-assistant-trigger.el-button {
  width: 50px;
  height: 50px;
  border-radius: 50%;
  box-shadow: var(--el-box-shadow-light);
}
.assistant-robot-icon {
  position: relative;
  width: 19px;
  height: 15px;
  border: 2px solid currentColor;
  border-radius: 5px;
}
.assistant-robot-icon::before,
.assistant-robot-icon::after {
  position: absolute;
  content: '';
  background: currentColor;
}
.assistant-robot-icon::before {
  top: -6px;
  left: calc(50% - 1px);
  width: 2px;
  height: 5px;
  border-radius: 2px;
}
.assistant-robot-icon::after {
  top: 4px;
  left: 3px;
  width: 3px;
  height: 3px;
  border-radius: 50%;
  box-shadow: 6px 0 currentColor;
}
.statistics-assistant {
  width: min(420px, calc(100vw - 32px));
  height: min(600px, calc(100dvh - 32px));
  overflow: auto;
  overscroll-behavior: contain;
  border-radius: var(--el-border-radius-base);
  box-shadow: var(--el-box-shadow-light);
}
.statistics-assistant :deep(.asset-analysis) {
  min-height: 100%;
}
.statistics-assistant :deep(.asset-analysis > .el-card__header) {
  position: sticky;
  top: 0;
  z-index: 5;
  background: var(--el-bg-color);
}
.statistics-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(145px, 1fr));
  gap: 10px;
  margin-bottom: 16px;
}
.statistics-charts {
  display: grid;
  gap: 16px;
}
.statistics-chart-pair {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}
.distribution-bar { grid-column: span 2; }
.distribution-ring { grid-column: 3; }
.statistics-chart-pair > .showing-details { grid-column: 1 / -1; }
@container (max-width: 640px) {
  .statistics-chart-pair { grid-template-columns: minmax(0, 1fr); }
  .distribution-bar, .distribution-ring { grid-column: 1; }
}
</style>
