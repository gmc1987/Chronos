<template>
  <el-card shadow="never" class="statistics-drill" :class="{ 'showing-details': second }">
    <template #header><strong>{{ title }}</strong></template>
    <div class="drill-controls">
      <el-button v-if="second || (first && !initialSelection)" @click="back">{{ second ? '返回细分分布' : '返回资产分布' }}</el-button>
      <span v-if="first">{{ first.label }}<template v-if="second"> / {{ second.label }}</template></span>
      <el-radio-group v-if="!second" v-model="metric" @change="refreshBreakdown">
        <el-radio-button value="ASSET_COUNT">资产数量</el-radio-button>
        <el-radio-button value="ASSET_VALUE">资产原值</el-radio-button>
        <el-radio-button v-if="initialMetric === 'ASSET_CATEGORY_COUNT'" value="ASSET_CATEGORY_COUNT">资产种类数</el-radio-button>
      </el-radio-group>
      <el-select v-if="first && !second" v-model="childDimension" aria-label="细分维度" style="width: 145px" @change="refreshBreakdown">
        <el-option v-for="(label, key) in childDimensions" :key="key" :value="key" :label="label" />
      </el-select>
    </div>
    <div v-show="!second" v-loading="first ? busy : rootBusy">
      <div ref="chartElement" class="statistics-chart" role="img" :aria-label="first ? '细分' + title : title" />
      <p v-if="chartRows.length === 0 && !(first ? busy : rootBusy)" class="chart-empty">暂无数据</p>
      <p v-if="(first ? state?.totalElements : root?.totalElements) > chartRows.length" class="chart-note">图表展示当前页分组。</p>
      <details v-if="!first && chartRows.length" class="chart-groups">
        <summary>查看分组</summary>
        <el-table :data="chartRows" size="small">
          <el-table-column :label="dimensions[dimension]">
            <template #default="{ row }"><el-button link type="primary" @click="drill(row)">{{ label(dimension, row.group_label) }}</el-button></template>
          </el-table-column>
          <el-table-column prop="asset_count" label="资产数量" />
          <el-table-column prop="asset_value" label="资产原值（元）" />
        </el-table>
      </details>
      <el-table v-if="first" :data="state?.content || []" size="small">
        <el-table-column :label="dimensions[childDimension]">
          <template #default="{ row }"><el-button link type="primary" @click="drill(row)">{{ label(childDimension, row.group_label) }}</el-button></template>
        </el-table-column>
        <el-table-column prop="asset_count" label="资产数量" />
        <el-table-column prop="asset_value" label="资产原值（元）" />
      </el-table>
    </div>
    <template v-if="second">
      <el-form inline @submit.prevent="searchDetails">
        <el-form-item label="明细关键词">
          <el-input v-model="detailKeyword" clearable placeholder="资产编号、名称或场地" />
        </el-form-item>
        <el-button native-type="submit" type="primary">查询</el-button>
      </el-form>
      <el-button v-if="downloadDetails" :loading="exporting" :disabled="busy || !state?.totalElements"
        @click="exportDetails">下载当前明细 CSV</el-button>
      <el-table :data="state?.content || []" v-loading="busy" border>
        <el-table-column prop="asset_code" label="资产编号" min-width="120" />
        <el-table-column prop="asset_name" label="资产名称" min-width="150" />
        <el-table-column prop="school_name" label="学校" min-width="140" />
        <el-table-column prop="department_name" label="归属部门" min-width="135" />
        <el-table-column prop="venue_path" label="存放场地" min-width="140" />
        <el-table-column label="资产类型" min-width="120">
          <template #default="{ row }">{{ label('CATEGORY', row.category) }}</template>
        </el-table-column>
        <el-table-column label="资产状态" min-width="120">
          <template #default="{ row }">{{ label('STATUS', row.status) }}</template>
        </el-table-column>
        <el-table-column prop="asset_value" label="资产原值（元）" min-width="140" />
      </el-table>
    </template>
    <el-pagination v-if="first" :current-page="page + 1" :page-size="10" :total="state?.totalElements || 0"
      :disabled="busy" layout="total, prev, pager, next" class="asset-pagination" @current-change="loadPage" />
    <el-pagination v-else-if="root?.totalElements > 10" :current-page="root.number + 1" :page-size="10" :total="root.totalElements"
      :disabled="rootBusy" layout="prev, pager, next" class="asset-pagination" @current-change="loadRoot" />
  </el-card>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { init, use } from 'echarts/core'
import { BarChart, PieChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { assetStatistics, drillAssetStatistics, listAssetStatisticsDetails } from '../api'
import { assetDictionaryLabel } from '../assetRegistry'
import { collectAssetPages, downloadAssetCsv } from '../assetStatisticsDownload'

use([BarChart, PieChart, GridComponent, TooltipComponent, CanvasRenderer])
const props = defineProps({
  title: { type: String, required: true }, dimensions: { type: Object, required: true },
  dimension: { type: String, required: true }, filters: { type: Object, required: true },
  dictionary: { type: Object, required: true },
  initialSelection: Object,
  initialChildDimension: String,
  initialMetric: { type: String, default: 'ASSET_COUNT' },
  downloadDetails: Boolean,
})
const emit = defineEmits(['totals', 'metric-change'])
const chartElement = ref(null)
const first = ref(null), second = ref(null), childDimension = ref('STATUS')
const metric = ref(props.initialMetric), state = ref(null), page = ref(0), busy = ref(false)
const exporting = ref(false)
const root = ref(null), rootBusy = ref(false)
const detailKeyword = ref(''), appliedKeyword = ref('')
const dictKeys = { CATEGORY: 'category', SOURCE: 'source', STATUS: 'status' }
const label = (dimension, name) => name
  ? (dictKeys[dimension] ? assetDictionaryLabel(props.dictionary, dictKeys[dimension], name) : name)
  : '未填写'
const childDimensions = computed(() => Object.fromEntries(Object.entries(props.dimensions).filter(([key]) => key !== props.dimension)))
const chartRows = computed(() => (first.value ? state.value : root.value)?.content || [])
const displayedDimension = computed(() => first.value ? childDimension.value : props.dimension)
const wrapLabels = computed(() => ['SCHOOL', 'VENUE'].includes(displayedDimension.value))
const axisLabelFontSize = 12
const axisLabelLineHeight = 17
let chart, observer, generation = 0, rootGeneration = 0
let chartWidth = 0, labelContext

function wrapAxisLabel(name, width) {
  const lines = []
  for (const section of name.split('\n')) {
    let line = ''
    for (const character of section) {
      const next = line + character
      if (line && labelContext.measureText(next).width > width) {
        lines.push(line)
        line = character
      } else {
        line = next
      }
    }
    lines.push(line)
  }
  return lines.join('\n')
}

function render() {
  if (!chart || second.value) return
  const field = { ASSET_COUNT: 'asset_count', ASSET_CATEGORY_COUNT: 'asset_category_count', ASSET_VALUE: 'asset_value' }[metric.value]
  const names = chartRows.value.map(row => label(displayedDimension.value, row.group_label))
  const amounts = chartRows.value.map(row => Number(row[field] || 0))
  const isDistribution = ['CATEGORY', 'STATUS', 'SOURCE'].includes(displayedDimension.value) && amounts.every(n => n >= 0)
  const axisLabelWidth = Math.max(66, Math.min(192, Math.floor(chartElement.value.clientWidth * 0.42)))
  const wrappedLabels = wrapLabels.value ? names.map(name => {
    const displayName = displayedDimension.value === 'VENUE' ? name.replace(/\s+\/\s+/gu, ' /\n') : name
    return wrapAxisLabel(displayName, axisLabelWidth)
  }) : []
  const rowHeight = Math.max(1, ...wrappedLabels.map(name => name.split('\n').length)) * axisLabelLineHeight + 12
  chartElement.value.style.height = wrapLabels.value ? `${Math.max(280, 50 + rowHeight * names.length)}px` : ''
  const option = isDistribution
    ? { tooltip: { trigger: 'item', renderMode: 'richText' }, series: [{
        type: 'pie', radius: ['42%', '70%'], data: amounts.map((value, index) => ({ name: names[index], value })),
        label: { formatter: '{b}: {c}' },
      }] }
    : { tooltip: { trigger: 'axis', renderMode: 'richText' },
        grid: { left: wrapLabels.value ? axisLabelWidth + 16 : 108, right: 16, top: 20, bottom: 30 },
        xAxis: { type: 'value' }, yAxis: {
          type: 'category', inverse: true, data: names,
          axisLabel: wrapLabels.value
            ? { interval: 0, fontFamily: 'sans-serif', fontSize: axisLabelFontSize, lineHeight: axisLabelLineHeight,
                formatter: (name, index) => wrappedLabels[index] ?? name }
            : { width: 90, overflow: 'truncate' },
        },
        series: [{ type: 'bar', data: amounts, itemStyle: { color: '#237b67' }, barMaxWidth: 24 }] }
  chart.setOption(option, { notMerge: true })
}

function drill(row) {
  if (!row || busy.value || rootBusy.value) return
  const selection = { dimension: displayedDimension.value, key: row.group_key, label: label(displayedDimension.value, row.group_label) }
  if (!first.value) {
    first.value = selection
    childDimension.value = props.dimension === 'STATUS' ? 'CATEGORY' : 'STATUS'
  } else {
    second.value = selection
    detailKeyword.value = ''
    appliedKeyword.value = ''
  }
  state.value = null
  loadPage(1)
}

async function loadRoot(number = 1) {
  const current = ++rootGeneration
  rootBusy.value = true
  try {
    const { data } = await assetStatistics({ ...props.filters, dimension: props.dimension, page: number - 1, size: 10 })
    if (current !== rootGeneration) return
    root.value = data.groups
    emit('totals', data.totals)
  } catch {
    if (current !== rootGeneration) return
    root.value = null
    emit('totals', {})
  } finally {
    if (current === rootGeneration) rootBusy.value = false
  }
}

async function loadPage(number) {
  if (!first.value) return
  const current = ++generation
  page.value = number - 1
  busy.value = true
  try {
    const payload = { filters: props.filters, first: first.value, page: page.value, size: 10 }
    const { data } = second.value
      ? await listAssetStatisticsDetails({ ...payload, second: second.value, detailKeyword: appliedKeyword.value })
      : await drillAssetStatistics({ ...payload, dimension: childDimension.value, sort: metric.value })
    if (current === generation) state.value = second.value ? data : data.groups
  } catch {
    if (current === generation) state.value = null
  } finally {
    if (current === generation) busy.value = false
  }
}

function searchDetails() {
  appliedKeyword.value = detailKeyword.value.trim()
  loadPage(1)
}
async function exportDetails() {
  exporting.value = true
  const payload = { filters: props.filters, first: first.value, second: second.value, detailKeyword: appliedKeyword.value }
  try {
    const rows = await collectAssetPages(async (page, size) => (await listAssetStatisticsDetails({ ...payload, page, size })).data)
    downloadAssetCsv('资产分析明细.csv', [['资产编号', '资产名称', '学校', '归属部门', '存放场地', '资产类型', '资产状态', '资产原值（元）'],
      ...rows.map(row => [row.asset_code, row.asset_name, row.school_name, row.department_name, row.venue_path,
        label('CATEGORY', row.category), label('STATUS', row.status), row.asset_value])])
  } finally {
    exporting.value = false
  }
}
function back() {
  generation++
  state.value = null
  busy.value = false
  if (second.value) {
    second.value = null
    loadPage(1)
    nextTick(() => chart?.resize())
  } else {
    first.value = null
  }
}
watch(() => [props.dimension, props.filters], () => {
  generation++
  first.value = props.initialSelection || null
  second.value = null
  state.value = null
  root.value = null
  busy.value = false
  if (first.value) {
    childDimension.value = props.initialChildDimension || (props.dimension === 'STATUS' ? 'CATEGORY' : 'STATUS')
    loadPage(1)
  } else {
    loadRoot()
  }
  nextTick(() => chart?.resize())
}, { deep: true, immediate: true })
function refreshBreakdown() {
  if (first.value && !second.value) loadPage(1)
}
watch(metric, value => emit('metric-change', value))
watch([chartRows, displayedDimension, metric, () => props.dictionary, second], render, { flush: 'post' })
onMounted(() => {
  labelContext = document.createElement('canvas').getContext('2d')
  labelContext.font = `${axisLabelFontSize}px sans-serif`
  chart = init(chartElement.value)
  chart.on('click', event => drill(chartRows.value[event.dataIndex]))
  observer = new ResizeObserver(() => {
    const width = chartElement.value.clientWidth
    chart?.resize()
    if (width > 0 && width !== chartWidth) {
      chartWidth = width
      if (wrapLabels.value) render()
    }
  })
  observer.observe(chartElement.value)
  render()
})
onBeforeUnmount(() => { observer?.disconnect(); chart?.dispose() })
</script>

<style scoped>
.statistics-drill { min-width: 0; }
.showing-details { grid-column: 1 / -1; }
.drill-controls { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.statistics-chart { width: 100%; height: 280px; }
.chart-note, .chart-empty { margin: 0 0 8px; color: var(--el-text-color-secondary); font-size: 13px; }
.chart-empty { text-align: center; }
.chart-groups summary { cursor: pointer; color: var(--el-color-primary); }
</style>
