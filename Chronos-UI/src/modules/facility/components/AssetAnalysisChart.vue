<template>
  <section class="metric-chart">
    <div class="chart-header">
      <strong>{{ title }}</strong>
      <el-button link type="primary" @click="download">下载图表 PNG</el-button>
    </div>
    <div ref="element" class="canvas" :style="{ height: Math.max(245, 54 + rows.length * 32) + 'px' }"
      role="img" :aria-label="title" />
  </section>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { init, use } from 'echarts/core'
import { BarChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { downloadAssetFile } from '../assetStatisticsDownload'

use([BarChart, GridComponent, TooltipComponent, CanvasRenderer])

const props = defineProps({
  title: { type: String, required: true },
  rows: { type: Array, required: true },
  unit: { type: String, required: true },
})
const emit = defineEmits(['select'])
const element = ref(null)
let chart, observer

function render() {
  if (!chart) return
  chart.setOption({
    aria: { enabled: true },
    grid: { left: 12, right: 46, top: 12, bottom: 28, containLabel: true },
    tooltip: { trigger: 'item', renderMode: 'richText', valueFormatter: value => value == null ? '—' : value + props.unit },
    xAxis: { type: 'value', axisLabel: { formatter: '{value}' + (props.unit === '%' ? '%' : '') } },
    yAxis: { type: 'category', inverse: true, data: props.rows.map(row => row.label),
      axisLabel: { width: 165, overflow: 'truncate', interval: 0 } },
    series: [{ name: props.title, type: 'bar', data: props.rows.map(row => row.value), barMaxWidth: 20,
      itemStyle: { color: '#237b67', borderRadius: [0, 4, 4, 0] } }],
  }, { notMerge: true })
}

function download() {
  if (chart) downloadAssetFile(props.title + '.png', chart.getDataURL({ pixelRatio: 2, backgroundColor: '#fff' }))
}

watch(() => props.rows, render, { flush: 'post' })
onMounted(() => {
  chart = init(element.value)
  chart.on('click', event => emit('select', event.dataIndex))
  observer = new ResizeObserver(() => chart?.resize())
  observer.observe(element.value)
  render()
})
onBeforeUnmount(() => { observer?.disconnect(); chart?.dispose() })
</script>

<style scoped>
.metric-chart { min-width: 0; padding: 12px 16px 0; border: 1px solid var(--el-border-color-light); border-radius: 8px; }
.chart-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.canvas { width: 100%; }
</style>
