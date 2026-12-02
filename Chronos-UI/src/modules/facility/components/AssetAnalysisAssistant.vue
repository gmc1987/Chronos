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
          <el-alert v-else-if="feedback" :title="feedback" :type="failed ? 'error' : 'info'" :closable="false" />
          <el-button v-else-if="result" link type="primary" @click="resultOpen = true">查看分析结果</el-button>
        </div>
      </div>
      <div class="analysis-actions">
        <el-button v-if="lastQuestion" :disabled="busy" @click="reset">结束本次对话</el-button>
        <el-button native-type="submit" type="primary" :loading="busy" :disabled="!question.trim()">开始分析</el-button>
      </div>
    </el-form>
    <AssetAnalysisResult v-if="result" :key="result.version" v-model="resultOpen"
      :result="result" :dictionary="dictionary" />
  </el-card>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { listKnowledgeBases } from '../../../api/admin'
import { hasAdminPermission } from '../../../store/auth'
import { analyzeAssets } from '../api'
import AssetAnalysisResult from './AssetAnalysisResult.vue'

const props = defineProps({ organizationId: String, dictionary: { type: Object, required: true } })
const question = ref(''), lastQuestion = ref(''), clarification = ref('')
const feedback = ref(''), failed = ref(false)
const intent = ref(null), result = ref(null), resultOpen = ref(false)
const knowledgeBaseId = ref(''), bases = ref([]), busy = ref(false)
let generation = 0

async function ask() {
  if (busy.value || !question.value.trim()) return
  const current = ++generation
  busy.value = true
  const text = question.value.trim()
  resultOpen.value = false
  result.value = null
  feedback.value = ''
  failed.value = false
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
    if (clarification.value) return
    if (!data.summary) {
      feedback.value = '服务未返回统计结果，请重试。'
      failed.value = true
      return
    }
    intent.value = data.intent
    if (Number(data.summary.totals.asset_count) === 0) {
      feedback.value = '当前机构和筛选条件下未查到资产。'
      return
    }
    result.value = { ...data, question: text, dashboardOrganizationId: props.organizationId, version: current }
    resultOpen.value = true
  } catch (error) {
    if (current !== generation) return
    lastQuestion.value = text
    clarification.value = ''
    feedback.value = error?.message || '资产统计请求失败，请稍后重试。'
    failed.value = true
  } finally {
    if (current === generation) busy.value = false
  }
}

function reset() {
  generation++
  busy.value = false
  lastQuestion.value = ''
  clarification.value = ''
  feedback.value = ''
  failed.value = false
  resultOpen.value = false
  question.value = ''
  intent.value = null
  result.value = null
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
