<template>
  <section class="asset-page">
    <h2>我的资产盘点</h2>
    <el-form inline class="asset-filters" @submit.prevent="page = 1; load()">
      <el-form-item label="关键词"><el-input v-model="keyword" clearable placeholder="任务、部门或场地" /></el-form-item>
      <el-form-item label="状态"><el-select v-model="status" clearable style="width: 120px">
        <el-option v-for="(label, value) in states" :key="value" :value="value" :label="label" />
      </el-select></el-form-item>
      <el-form-item><el-button type="primary" native-type="submit">查询</el-button></el-form-item>
    </el-form>
    <el-table :data="rows" v-loading="loading" border>
      <el-table-column prop="title" label="盘点任务" min-width="160" />
      <el-table-column prop="department_name" label="负责部门" min-width="120" />
      <el-table-column prop="location" label="场地" min-width="185" />
      <el-table-column label="进度" width="90"><template #default="{ row }">{{ row.counted }} / {{ row.item_count }}</template></el-table-column>
      <el-table-column label="状态" width="95"><template #default="{ row }">{{ states[row.status] }}</template></el-table-column>
      <el-table-column label="操作" width="150" fixed="right"><template #default="{ row }">
        <el-button v-if="row.status === 'OPEN'" link type="primary" :disabled="busy" @click="act(row.id, 'claim', '已领取')">领取</el-button>
        <el-button link type="primary" @click="open(row)">{{ row.status === 'OPEN' ? '查看清单' : '查看与盘点' }}</el-button>
      </template></el-table-column>
    </el-table>
    <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total,prev,pager,next" class="asset-pagination" @current-change="load" />
    <el-dialog v-model="show" :title="group?.title" width="min(940px,96vw)" destroy-on-close>
      <el-alert v-if="group?.last_opinion && group.attempt > 1" type="warning" :closable="false" :title="group.last_opinion" />
      <template v-if="editable">
        <el-form inline class="asset-filters" @submit.prevent="scan">
          <el-form-item label="扫描二维码"><el-input v-model="token" clearable placeholder="使用扫码枪扫描资产标签" /></el-form-item>
          <el-form-item><el-button type="primary" native-type="submit" :loading="busy">识别资产</el-button></el-form-item>
        </el-form>
        <el-form v-if="match" label-width="90px">
          <el-form-item label="资产">{{ match.asset_code }} · {{ match.asset_name }}</el-form-item>
          <el-form-item label="盘点结果">
            <el-radio-group v-model="result"><el-radio value="IN_USE">在用</el-radio><el-radio value="DAMAGED">损坏</el-radio><el-radio value="OTHER">其他</el-radio></el-radio-group>
          </el-form-item>
          <el-form-item label="备注"><el-input v-model="remark" maxlength="500" /></el-form-item>
          <el-form-item><el-button :loading="busy" type="primary" @click="record">保存盘点结果</el-button></el-form-item>
        </el-form>
      </template>
      <AssetStocktakeItems v-if="group" :key="group.id + ':' + revision" :query="queryItems" @missing="recordMissing" :can-mark-missing="editable" />
      <template #footer>
        <el-button @click="show = false">关闭</el-button>
        <el-button v-if="editable" type="primary" :disabled="group.counted !== group.item_count" :loading="busy" @click="submit">提交复核</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AssetStocktakeItems from '../components/AssetStocktakeItems.vue'
import { myStocktakeGroup, myStocktakeGroups, myStocktakeItems, stocktakeAction } from '../api'
const states = { OPEN: '待领取', COUNTING: '盘点中', REVIEW: '待复核', RECOUNT: '待重盘', APPROVED: '已通过' }
const rows = ref([]), page = ref(1), total = ref(0), keyword = ref(''), status = ref(''), loading = ref(false)
const busy = ref(false), show = ref(false), group = ref(null), token = ref(''), match = ref(null), result = ref('IN_USE'), remark = ref('')
const revision = ref(0)
const editable = computed(() => ['COUNTING', 'RECOUNT'].includes(group.value?.status))
const queryItems = params => myStocktakeItems(group.value.id, params)
let generation = 0
let verifiedToken = ''
async function load() {
  const version = ++generation
  loading.value = true
  try {
    const { data } = await myStocktakeGroups({ page: page.value - 1, size: 10, keyword: keyword.value, status: status.value })
    if (version !== generation) return
    rows.value = data.content
    total.value = data.totalElements
    const refreshed = rows.value.find(row => row.id === group.value?.id)
    if (refreshed) group.value = refreshed
  } finally { if (version === generation) loading.value = false }
}
onMounted(load)
function open(row) {
  group.value = row
  token.value = ''
  match.value = null
  show.value = true
}
async function act(id, action, message, payload) {
  if (busy.value) return
  busy.value = true
  try {
    await stocktakeAction(id, action, payload)
    ElMessage.success(message)
    revision.value++
    if (group.value?.id === id) group.value = (await myStocktakeGroup(id)).data
    await load()
    return true
  } finally { busy.value = false }
}
async function scan() {
  if (busy.value || !token.value.trim()) return
  busy.value = true
  match.value = null
  const scanned = token.value.trim()
  try {
    const { data } = await stocktakeAction(group.value.id, 'scan', { qrToken: scanned })
    verifiedToken = scanned
    match.value = data
    result.value = 'IN_USE'
    remark.value = ''
  } finally { busy.value = false }
}
async function record() {
  if (await act(group.value.id, 'observations', '已记录', { qrToken: verifiedToken, result: result.value, remark: remark.value })) {
    match.value = null
    token.value = ''
  }
}
async function recordMissing(row) {
  let value
  try {
    ({ value } = await ElMessageBox.prompt('填写未找到资产的原因', '未找到登记', {
      inputValidator: text => !!text?.trim() || '请填写原因',
    }))
  } catch { return }
  await act(group.value.id, 'observations', '已登记未找到', { assetId: row.asset_id, result: 'MISSING', remark: value })
}
async function submit() {
  try { await ElMessageBox.confirm('提交后本轮结果将锁定并交给资产审核员复核。', '提交盘点结果') } catch { return }
  if (await act(group.value.id, 'submit', '已提交复核')) show.value = false
}
</script>
<style src="../assetPages.css"></style>
