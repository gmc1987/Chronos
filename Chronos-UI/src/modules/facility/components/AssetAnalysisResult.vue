<template>
  <el-dialog v-model="visible" title="资产统计分析结果" width="min(1120px, 96vw)" append-to-body destroy-on-close>
    <div class="result-layout">
      <div class="result-heading">
        <div>
          <strong>{{ result.question }}</strong>
          <p>{{ result.organizationName || '账号授权范围' }} · {{ filterLabel }}</p>
        </div>
        <el-button v-if="!drilling" :loading="exporting" @click="exportResult">下载分析结果 CSV</el-button>
        <el-button v-else @click="drilling = false">返回分析结果</el-button>
      </div>

      <template v-if="!drilling">
        <div class="indicators">
          <div v-for="metric in metrics" :key="metric" class="indicator">
            <span>{{ definitions[metric].label }}</span>
            <strong>{{ total(metric) }}<small> {{ definitions[metric].totalUnit }}</small></strong>
          </div>
        </div>
        <template v-if="dimensions.length && groups.totalElements">
          <p class="chart-note">点击图表或下方分组进入细分。<template v-if="groups.totalPages > 1">图表展示当前页。</template></p>
          <div v-loading="busy" class="analysis-charts">
            <AssetAnalysisChart v-for="metric in metrics" :key="metric" :title="definitions[metric].label"
              :unit="definitions[metric].unit" :rows="chartRows(metric)" @select="index => openGroup(groups.content[index], metric)" />
          </div>
          <details>
            <summary>查看分组数据</summary>
            <el-table :data="groups.content" border>
              <el-table-column label="分组" min-width="185">
                <template #default="{ row }"><el-button link type="primary" @click="openGroup(row, metrics[0])">{{ groupName(row) }}</el-button></template>
              </el-table-column>
              <el-table-column v-for="metric in metrics" :key="metric" :label="definitions[metric].label">
                <template #default="{ row }">{{ formatMetric(metric, metricValue(metric, row)) }}</template>
              </el-table-column>
            </el-table>
          </details>
          <el-pagination v-if="groups.totalPages > 1" :current-page="groups.number + 1" :page-size="groups.size"
            :total="groups.totalElements" :disabled="busy" layout="total, prev, pager, next" @current-change="loadPage" />
        </template>
        <el-empty v-else-if="!summary.totals.asset_count" description="当前条件下没有资产" :image-size="72" />
        <el-button v-else @click="openGroup(null, metrics[0])">查看资产构成及明细</el-button>
      </template>

      <AssetStatisticsDrill v-else title="资产构成与明细" :dimension="dimensions[0] || 'CATEGORY'"
        :dimensions="dimensionLabels" :initial-selection="selectedGroup" :initial-child-dimension="dimensions[1]"
        :initial-metric="drillMetric" :filters="filters" :dictionary="dictionary" download-details />
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { assetDictionaryLabel } from '../assetRegistry'
import { collectAssetPages, downloadAssetCsv } from '../assetStatisticsDownload'
import { listAssetAnalysisPage } from '../api'
import AssetAnalysisChart from './AssetAnalysisChart.vue'
import AssetStatisticsDrill from './AssetStatisticsDrill.vue'

const visible = defineModel(Boolean)
const props = defineProps({
  result: { type: Object, required: true },
  dictionary: { type: Object, required: true },
})

const definitions = {
  COUNT: { label: '资产件数', field: 'asset_count', unit: '件', totalUnit: '件', sort: 'ASSET_COUNT' },
  CATEGORY_COUNT: { label: '资产种类数', field: 'asset_category_count', unit: '种', totalUnit: '种', sort: 'ASSET_CATEGORY_COUNT' },
  ORIGINAL_VALUE: { label: '资产原值', field: 'asset_value', unit: '元', totalUnit: '元', sort: 'ASSET_VALUE' },
  COUNT_SHARE: { label: '数量占比', field: 'asset_count', unit: '%', totalUnit: '件（占比分母）', sort: 'ASSET_COUNT' },
  VALUE_SHARE: { label: '原值占比', field: 'asset_value', unit: '%', totalUnit: '元（占比分母）', sort: 'ASSET_VALUE' },
}
const dimensionLabels = { SCHOOL: '学校', DEPARTMENT: '部门', VENUE: '存放场地', CATEGORY: '资产类型', SOURCE: '资产来源', STATUS: '资产状态' }
const dictionaryKeys = { CATEGORY: 'category', SOURCE: 'source', STATUS: 'status' }
const summary = ref(props.result.summary)
const busy = ref(false), exporting = ref(false), drilling = ref(false)
const selectedGroup = ref(null), drillMetric = ref('ASSET_COUNT')
const organizationId = props.result.intent.organizationId || props.result.dashboardOrganizationId || undefined
const { category, source, status, keyword, dimensions, metrics } = props.result.intent
const filters = { organizationId, category, source, status, keyword }
const groups = computed(() => summary.value.groups)
const filterLabel = computed(() => {
  const names = ['category', 'source', 'status'].filter(key => filters[key]).map(key => assetDictionaryLabel(props.dictionary, key, filters[key]))
  if (keyword) names.push(keyword)
  return names.join(' / ') || '全部资产'
})

const number = (value, decimals) => Number(value).toLocaleString('zh-CN', {
  minimumFractionDigits: decimals, maximumFractionDigits: decimals,
})
const total = metric => number(summary.value.totals[definitions[metric].field], definitions[metric].field === 'asset_value' ? 2 : 0)
const groupLabel = (dimension, name) => name
  ? (dictionaryKeys[dimension] ? assetDictionaryLabel(props.dictionary, dictionaryKeys[dimension], name) : name)
  : '未填写'
const groupLabels = row => dimensions.map((dimension, index) => groupLabel(dimension, index ? row.second_label : row.group_label))
const groupName = row => groupLabels(row).join(' / ')

function metricValue(metric, row) {
  const { field, unit } = definitions[metric]
  const amount = Number(row[field] ?? 0)
  if (unit !== '%') return amount
  const denominator = Number(summary.value.totals[field] ?? 0)
  return denominator === 0 ? null : Number((amount * 100 / denominator).toFixed(2))
}

function formatMetric(metric, value) {
  if (value === null) return '—'
  const { unit } = definitions[metric]
  return number(value, unit === '元' || unit === '%' ? 2 : 0) + ' ' + unit
}

const chartRows = metric => groups.value.content.map(row => ({ label: groupName(row), value: metricValue(metric, row) }))

function openGroup(row, metric) {
  selectedGroup.value = row ? { dimension: dimensions[0], key: row.group_key, label: groupLabel(dimensions[0], row.group_label) } : null
  drillMetric.value = definitions[metric].sort
  drilling.value = true
}

const requestPage = (page, size) => listAssetAnalysisPage({ intent: props.result.intent, organizationId, page, size })

async function loadPage(page) {
  busy.value = true
  try {
    summary.value = (await requestPage(page - 1, groups.value.size)).data
  } finally {
    busy.value = false
  }
}

async function exportResult() {
  exporting.value = true
  try {
    const headings = [['统计问题', props.result.question], ['机构', props.result.organizationName || '账号授权范围'],
      ['筛选条件', filterLabel.value],
      ...metrics.map(metric => [definitions[metric].label, total(metric) + ' ' + definitions[metric].totalUnit])]
    const rows = dimensions.length
      ? await collectAssetPages(async (page, size) => (await requestPage(page, size)).data.groups)
      : []
    downloadAssetCsv('资产统计分析结果.csv', [...headings, [],
      ...(dimensions.length ? [[...dimensions.map(key => dimensionLabels[key]), ...metrics.map(metric => definitions[metric].label)],
        ...rows.map(row => [...groupLabels(row), ...metrics.map(metric => formatMetric(metric, metricValue(metric, row)))])] : [])])
  } finally {
    exporting.value = false
  }
}
</script>

<style scoped>
.result-layout { display: grid; gap: 16px; }
.result-heading { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: start; gap: 12px; }
.result-heading p, .chart-note { margin: 6px 0 0; color: var(--el-text-color-secondary); }
.indicators, .analysis-charts { display: grid; gap: 12px; grid-template-columns: repeat(auto-fit, minmax(min(100%, 210px), 1fr)); }
.analysis-charts { grid-template-columns: repeat(auto-fit, minmax(min(100%, 400px), 1fr)); }
.indicator { display: grid; gap: 8px; padding: 14px 18px; border-radius: 8px; background: var(--el-fill-color-light); }
.indicator strong { font-size: 28px; line-height: 1.2; }
.indicator small { font-size: 13px; }
summary { cursor: pointer; color: var(--el-color-primary); }
</style>
