<script setup>
import { onMounted, ref } from 'vue'
import { checkinInstructions, submitCheckinDocument } from '../api/studentOperations'

const token = new URLSearchParams(window.location.hash.slice(1)).get('token') || ''
const instructions = ref('')
const error = ref('')
const loading = ref(false)
const file = ref(null)
const submitted = ref(false)
onMounted(async () => {
  if (!token) {
    error.value = '请打开学校发给你的完整补件链接。'
    return
  }
  loading.value = true
  try {
    instructions.value = (await checkinInstructions(token)).data
  } catch (cause) {
    error.value = cause.message || '补件链接不可用'
  } finally {
    loading.value = false
  }
})

async function send() {
  if (!file.value || submitted.value) return
  loading.value = true
  try {
    await submitCheckinDocument(token, file.value)
    submitted.value = true
    window.history.replaceState(null, '', window.location.pathname)
  } catch (cause) {
    error.value = cause.message || '补件提交失败'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <main class="checkin" v-loading="loading">
    <h1>新生报到补件</h1>
    <el-result v-if="submitted" icon="success" title="材料已提交" sub-title="学校审核完成后会与你联系。" />
    <template v-else>
      <el-alert v-if="error" type="error" :title="error" :closable="false" />
      <form v-if="instructions" @submit.prevent="send">
        <p>{{ instructions }}</p>
        <label for="admission-document">选择补件材料</label>
        <input id="admission-document" type="file" @change="file = $event.target.files?.[0] || null" />
        <el-button native-type="submit" type="primary" :disabled="!file" :loading="loading">提交补件</el-button>
      </form>
    </template>
  </main>
</template>

<style scoped>
.checkin { width: min(540px, calc(100% - 40px)); margin: 12vh auto; padding: 24px; background: #fff; border: 1px solid #e3e8ef; border-radius: 12px; }
form { display: grid; gap: 14px; }
form p { white-space: pre-wrap; margin: 0; }
</style>
