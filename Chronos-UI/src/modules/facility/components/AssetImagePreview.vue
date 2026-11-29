<template>
  <span ref="container" class="asset-image-container" :class="{ thumbnail }">
    <img v-if="source" class="asset-image" :src="source" alt="资产图片" @error="invalid = true" v-show="!invalid" />
    <span v-if="invalid">加载失败</span>
    <span v-else-if="loading">加载中</span>
    <span v-else-if="visible && !source">暂无图片</span>
  </span>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { loadAssetImage } from '../api'

const props = defineProps({ path: String, embedded: Object, localFile: File, thumbnail: Boolean })
const container = ref(null)
const visible = ref(!props.thumbnail || typeof IntersectionObserver === 'undefined')
let observer
onMounted(() => {
  if (visible.value) return
  observer = new IntersectionObserver(entries => {
    if (!entries.some(entry => entry.isIntersecting)) return
    visible.value = true
    observer.disconnect()
  })
  observer.observe(container.value)
})
onBeforeUnmount(() => observer?.disconnect())
const source = ref('')
const loading = ref(false)
const invalid = ref(false)
watch(() => [visible.value, props.path, props.embedded, props.localFile], async ([ready, path, embedded, file], _, cleanup) => {
  let active = true
  let url = ''
  cleanup(() => {
    active = false
    if (url) URL.revokeObjectURL(url)
  })
  source.value = ''
  loading.value = false
  invalid.value = false
  if (!ready) return
  if (embedded) {
    source.value = `data:${embedded.contentType};base64,${embedded.data}`
    return
  }
  if (!file && !path) return
  try {
    loading.value = !file
    const blob = file || await loadAssetImage(path)
    if (!active) return
    url = URL.createObjectURL(blob)
    source.value = url
  } catch {
    if (active) invalid.value = true
  } finally {
    if (active) loading.value = false
  }
}, { immediate: true })
</script>

<style scoped>
.asset-image-container { display: inline-flex; align-items: center; }
.thumbnail { min-width: 44px; min-height: 40px; justify-content: center; font-size: 12px; }
.thumbnail .asset-image { max-width: 52px; max-height: 40px; }
.asset-image { display: block; width: auto; max-width: min(180px, 100%); max-height: 130px; object-fit: contain; border-radius: 4px; }
</style>
