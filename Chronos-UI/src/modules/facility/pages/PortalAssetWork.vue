<template>
  <section class="asset-page">
    <h2>资产办理</h2>
    <el-tabs v-model="tab">
      <el-tab-pane label="我的资产签收" name="issues" lazy>
        <el-form class="asset-filters" inline @submit.prevent="search">
          <el-form-item label="关键词"><el-input v-model="filters.keyword" clearable placeholder="资产名称、编号或出库标题" /></el-form-item>
          <el-form-item label="状态"><el-select v-model="filters.status" clearable>
            <el-option v-for="(label, value) in states" :key="value" :value="value" :label="label" />
          </el-select></el-form-item>
          <el-form-item><el-button type="primary" native-type="submit">查询</el-button><el-button @click="reset">重置</el-button></el-form-item>
        </el-form>
        <el-table :data="rows" v-loading="loading" border>
          <el-table-column prop="title" label="出库申请" min-width="170" />
          <el-table-column prop="asset_code" label="资产编号" width="130" />
          <el-table-column prop="asset_name" label="资产名称" min-width="130" />
          <el-table-column prop="location" label="存放地点" min-width="180" />
          <el-table-column prop="handed_over_by" label="交接人" width="125" />
          <el-table-column label="签收时间" width="170"><template #default="{ row }">{{ assetWorkTime(row.received_at) }}</template></el-table-column>
          <el-table-column label="状态" width="100"><template #default="{ row }">{{ states[row.status] }}</template></el-table-column>
          <el-table-column label="操作" width="100" fixed="right"><template #default="{ row }">
            <el-button v-if="row.status === 'AWAITING_RECEIPT'" link type="primary" :loading="receiving === row.id"
              @click="receive(row)">确认签收</el-button>
          </template></el-table-column>
        </el-table>
        <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50,100]" :total="total"
          layout="total, sizes, prev, pager, next" class="asset-pagination" />
      </el-tab-pane>
      <el-tab-pane label="我的维保工单" name="maintenance" lazy><AssetMaintenanceOrders /></el-tab-pane>
    </el-tabs>
  </section>
</template>
<script setup>
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AssetMaintenanceOrders from '../components/AssetMaintenanceOrders.vue'
import { myAssetIssues, receiveAssetIssue } from '../api'
import { useFacilityPage } from '../useFacilityPage'
import { assetWorkTime } from '../assetWorkLabels'

const tab = ref(useRoute().query.tab === 'maintenance' ? 'maintenance' : 'issues')
const states = { AWAITING_RECEIPT: '待签收', COMPLETED: '已签收' }
const sessionScope = ref('portal')
const { rows, filters, loading, page, size, total, load, search, reset } =
  useFacilityPage(sessionScope, params => myAssetIssues({ ...params, organizationId: undefined }), { keyword: '', status: '' })
const receiving = ref('')
async function receive(row) {
  try { await ElMessageBox.confirm(`确认已收到实物「${row.asset_name}」？签收后将更新资产台账。`, '确认签收', { type: 'warning' }) }
  catch { return }
  receiving.value = row.id
  try {
    await receiveAssetIssue(row.id)
    ElMessage.success('资产已签收')
    await load()
  } finally { receiving.value = '' }
}
</script>
<style src="../assetPages.css"></style>
