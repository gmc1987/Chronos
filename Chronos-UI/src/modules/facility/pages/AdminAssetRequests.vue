<template>
  <section class="asset-page">
    <h2>资产申请与审批</h2>
    <AssetLifecycleRequests :dictionary="dictionary" />
  </section>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import AssetLifecycleRequests from '../components/AssetLifecycleRequests.vue'
import { loadAssetDictionaries } from '../assetRegistry'
const dictionary = ref({})
onMounted(async () => { dictionary.value = await loadAssetDictionaries() })
</script>

<style src="../assetPages.css"></style>
