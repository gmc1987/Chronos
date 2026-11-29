<template>
  <el-card shadow="never" class="asset-analysis">
    <template #header>
      <div class="analysis-heading">
        <strong>资产统计分析助手</strong>
        <slot name="actions" />
      </div>
    </template>
    <el-form label-position="left" label-width="88px" class="analysis-form" @submit.prevent="ask">
      <div class="analysis-workspace">
        <el-form-item v-if="bases.length" label="参考知识库">
          <el-select v-model="knowledgeBaseId" clearable placeholder="可选">
            <el-option v-for="base in bases" :key="base.id" :label="base.baseName" :value="base.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="统计问题" class="analysis-question">
          <el-input v-model="question" type="textarea" resize="none" maxlength="1000" show-word-limit
            placeholder="例如：按部门和资产类型统计在用资产的件数和原值，按原值取前十" />
        </el-form-item>
        <div v-if="lastQuestion" class="analysis-result">
          <p>{{ lastQuestion }}</p>
          <el-alert v-if="clarification" :title="clarification" type="info" :closable="false" />
          <template v-else-if="summary">
            <p>{{ scopeLabel }} · {{ filterLabel }} · 占比按筛选范围总量计算</p>
            <p>{{ totalLabel }}</p>
            <el-table v-if="intent.dimensions.length" :data="summary.groups.content" v-loading="busy" border>
              <el-table-column v-for="(dimension, index) in intent.dimensions" :key="dimension"
                :label="dimensionLabels[dimension]" min-width="145">
                <template #default="{ row }">{{ groupLabel(dimension, index ? row.second_label : row.group_label) }}</template>
              </el-table-column>
              <el-table-column v-for="metric in intent.metrics" :key="metric" :label="metricLabels[metric]" min-width="130">
                <template #default="{ row }">{{ value(metric, row) }}</template>
              </el-table-column>
            </el-table>
            <el-pagination v-if="intent.dimensions.length" :current-page="summary.groups.number + 1" :page-size="10"
              :total="summary.groups.totalElements" :disabled="busy" layout="total, prev, pager, next"
              class="asset-pagination" @current-change="loadPage" />
          </template>
        </div>
      </div>
      <div class="analysis-actions">
        <el-button v-if="lastQuestion" :disabled="busy" @click="reset">结束本次对话</el-button>
        <el-button native-type="submit" type="primary" :loading="busy" :disabled="!question.trim()">开始分析</el-button>
      </div>
    </el-form>
  </el-card>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { listKnowledgeBases } from '../../../api/admin'
import { hasAdminPermission } from '../../../store/auth'
import { assetDictionaryLabel } from '../assetRegistry'
import { analyzeAssets, listAssetAnalysisPage } from '../api'

const props = defineProps({ organizationId: String, dictionary: { type: Object, required: true } })
const question = ref(''), lastQuestion = ref(''), clarification = ref('')
const intent = ref(null), summary = ref(null), knowledgeBaseId = ref(''), bases = ref([]), busy = ref(false)
let generation = 0
const metricLabels = {
  COUNT: '资产数量', ORIGINAL_VALUE: '资产原值（元）', COUNT_SHARE: '数量占比', VALUE_SHARE: '原值占比',
}
const dimensionLabels = { SCHOOL: '学校', DEPARTMENT: '部门', VENUE: '存放场地', CATEGORY: '资产类型', SOURCE: '资产来源', STATUS: '资产状态' }
const dictionaryKeys = { CATEGORY: 'category', SOURCE: 'source', STATUS: 'status' }
const scopeLabel = computed(() => props.organizationId ? '按看板所选机构统计' : '按账号授权范围统计')
const filterLabel = computed(() => {
  const labels = ['category', 'source', 'status'].filter(key => intent.value?.[key])
    .map(key => assetDictionaryLabel(props.dictionary, key, intent.value[key]))
  if (intent.value?.keyword) labels.push(intent.value.keyword)
  return labels.length ? labels.join(' / ') : '全部资产'
})
const totalLabel = computed(() => {
  if (!summary.value) return ''
  const metrics = intent.value.metrics
  const totals = summary.value.totals
  const parts = []
  if (metrics.includes('COUNT') || metrics.includes('COUNT_SHARE')) parts.push('共 ' + totals.asset_count + ' 件')
  if (metrics.includes('ORIGINAL_VALUE') || metrics.includes('VALUE_SHARE')) parts.push('原值合计 ' + money(totals.asset_value) + ' 元')
  return parts.join('，')
})
const money = amount => Number(amount ?? 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const groupLabel = (dimension, label) => label
  ? (dictionaryKeys[dimension] ? assetDictionaryLabel(props.dictionary, dictionaryKeys[dimension], label) : label)
  : '未填写'

function value(metric, row) {
  if (metric === 'COUNT') return row.asset_count
  if (metric === 'ORIGINAL_VALUE') return money(row.asset_value)
  const key = metric === 'COUNT_SHARE' ? 'asset_count' : 'asset_value'
  const denominator = Number(summary.value.totals[key])
  return denominator === 0 ? '—' : (100 * Number(row[key]) / denominator).toFixed(2) + '%'
}

async function ask() {
  if (busy.value || !question.value.trim()) return
  const current = ++generation
  busy.value = true
  const text = question.value.trim()
  try {
    const contextualQuestion = clarification.value && lastQuestion.value
      ? '上轮问题：' + lastQuestion.value + '\n补充：' + text
      : text
    const { data } = await analyzeAssets({
      question: contextualQuestion.slice(0, 1000), previous: intent.value,
      organizationId: props.organizationId || undefined, knowledgeBaseId: knowledgeBaseId.value || undefined,
    })
    if (current !== generation) return
    lastQuestion.value = text
    question.value = ''
    clarification.value = data.intent.clarification || ''
    summary.value = data.summary
    if (data.summary) intent.value = data.intent
  } catch {
    // The shared HTTP client displays the service error.
  } finally {
    if (current === generation) busy.value = false
  }
}

async function loadPage(page) {
  if (busy.value || !summary.value) return
  const current = ++generation
  busy.value = true
  try {
    const { data } = await listAssetAnalysisPage({
      intent: intent.value, organizationId: props.organizationId || undefined, page: page - 1, size: 10,
    })
    if (current === generation) summary.value = data
  } catch {
    // The shared HTTP client displays the service error.
  } finally {
    if (current === generation) busy.value = false
  }
}

function reset() {
  generation++
  busy.value = false
  lastQuestion.value = ''
  clarification.value = ''
  question.value = ''
  intent.value = null
  summary.value = null
}

watch(() => props.organizationId, reset)
watch(knowledgeBaseId, reset)
onMounted(async () => {
  if (!hasAdminPermission('education:ai:knowledge:view') && !hasAdminPermission('education:ai:knowledge:manage')) return
  try {
    const { data } = await listKnowledgeBases()
    bases.value = (data || []).filter(base => base.enabled)
  } catch {
    // The assistant can query the registered metrics without reference documents.
  }
})
</script>

<style scoped>
.asset-analysis {
  display: flex;
  flex-direction: column;
  height: 100%;
}
.asset-analysis :deep(.el-card__body),
.analysis-form {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
}
.analysis-workspace {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  overflow: auto;
  overscroll-behavior: contain;
}
.analysis-workspace > .el-form-item {
  flex-shrink: 0;
}
.analysis-workspace > .analysis-question {
  flex: 1 0 84px;
  margin-bottom: 0;
}
.analysis-question :deep(.el-form-item__content) {
  align-items: stretch;
}
.analysis-question :deep(.el-textarea),
.analysis-question :deep(.el-textarea__inner) {
  height: 100%;
}
.analysis-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.analysis-actions {
  display: flex;
  flex-shrink: 0;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 12px;
}
.analysis-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.analysis-form :deep(.el-select) {
  width: 100%;
}
.analysis-form :deep(.el-select__wrapper),
.analysis-form :deep(.el-textarea__inner) {
  background-color: #fff;
}
.analysis-result {
  flex: 0 0 auto;
  max-height: 45%;
  margin-top: 12px;
  overflow: auto;
  overflow-wrap: anywhere;
}
</style>
