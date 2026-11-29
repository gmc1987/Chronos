<template>
  <section class="asset-page">
    <h2>资产维保</h2>
    <el-tabs v-model="tab">
      <el-tab-pane label="维保工单" name="orders" lazy><AssetMaintenanceOrders management /></el-tab-pane>
      <el-tab-pane label="预防性保养" name="plans" lazy><AdminAssetOperations kind="maintenance" embedded /></el-tab-pane>
    </el-tabs>
  </section>
</template>
<script setup>
import { ref } from 'vue'
import AssetMaintenanceOrders from '../components/AssetMaintenanceOrders.vue'
import AdminAssetOperations from './AdminAssetOperations.vue'
const tab = ref('orders')
</script>
<style src="../assetPages.css"></style>
