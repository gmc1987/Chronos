<template>
  <el-dialog :model-value="visible" title="打印资产卡片" width="min(780px, 94vw)" @close="$emit('close')">
    <div ref="content" class="print-cards">
      <article v-for="{ asset, organizationName, qrPng } in cards" :key="asset.id" class="asset-label">
        <div>
          <h3>{{ organizationName }}</h3>
          <strong>{{ asset.assetName }}</strong>
          <p>资产编号 {{ asset.assetCode }}</p>
          <p>资产类型 {{ assetDictionaryLabel(dictionary, 'category', asset.category) }}</p>
          <p>存放地点 {{ assetLocationLabel(asset) }}</p>
          <p v-if="asset.details?.custodianName">责任人 {{ asset.details.custodianName }}</p>
        </div>
        <img :src="`data:image/png;base64,${qrPng}`" :alt="`${asset.assetCode} 二维码`" />
      </article>
    </div>
    <template #footer>
      <el-button @click="$emit('close')">关闭</el-button>
      <el-button type="primary" :disabled="!cards.length" @click="print">打印</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref } from 'vue'
import { assetDictionaryLabel, assetLocationLabel } from '../assetRegistry'

defineProps({ visible: Boolean, cards: { type: Array, required: true }, dictionary: { type: Object, required: true } })
defineEmits(['close'])
const content = ref(null)

async function print() {
  const frame = document.createElement('iframe')
  frame.title = '资产卡片打印'
  frame.style.cssText = 'position:fixed;width:0;height:0;border:0;inset:auto 0 0 auto'
  document.body.append(frame)
  const printDocument = frame.contentDocument
  const stylesheet = printDocument.createElement('style')
  stylesheet.textContent = `
    @page { margin: 12mm; }
    body { color: #111; font: 11pt sans-serif; }
    .print-cards { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 5mm; }
    .asset-label { display: flex; justify-content: space-between; align-items: center; gap: 3mm;
      border: 1px solid #222; padding: 3mm; min-height: 27mm; break-inside: avoid; overflow-wrap: anywhere; }
    .asset-label img { width: 26mm; height: 26mm; flex: 0 0 auto; }
    h3, p { margin: 0 0 2mm; }
  `
  printDocument.head.append(stylesheet)
  printDocument.body.append(printDocument.importNode(content.value, true))
  try {
    await Promise.all(Array.from(printDocument.images, image => image.decode()))
    frame.contentWindow.focus()
    frame.contentWindow.print()
  } finally {
    frame.remove()
  }
}
</script>

<style scoped>
.print-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(290px, 100%), 1fr)); gap: 12px; }
.asset-label { display: flex; justify-content: space-between; align-items: center; gap: 12px; border: 1px solid var(--el-border-color); padding: 12px; overflow-wrap: anywhere; }
.asset-label img { width: 96px; height: 96px; flex: 0 0 auto; }
.asset-label h3, .asset-label p { margin: 0 0 5px; }
</style>
