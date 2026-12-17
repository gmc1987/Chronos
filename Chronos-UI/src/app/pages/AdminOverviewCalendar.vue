<template>
  <section class="personal-calendar">
    <header class="calendar-heading">
      <h2>我的日历</h2>
      <el-button type="primary" size="small" @click="openEditor()">添加日程或提醒</el-button>
    </header>

    <div class="month-heading">
      <strong aria-live="polite">{{ monthLabel }}</strong>
      <div class="month-actions">
        <el-button size="small" aria-label="上个月" @click="moveMonth(-1)">‹</el-button>
        <el-button size="small" @click="selectDay(today)">今天</el-button>
        <el-button size="small" aria-label="下个月" @click="moveMonth(1)">›</el-button>
      </div>
    </div>
    <div class="calendar-grid">
      <div v-for="label in weekdays" :key="label" class="weekday">{{ label }}</div>
      <button v-for="day in monthDays" :key="day.key" type="button" class="day-button"
        :class="{ 'other-month': !day.inMonth, today: day.key === today, selected: day.key === selected }"
        :aria-pressed="day.key === selected"
        :aria-label="`${day.key}${dayCounts.get(day.key) ? `，${dayCounts.get(day.key)} 条事项` : ''}`"
        @click="selectDay(day.key)">
        <span>{{ day.number }}</span>
        <span v-if="dayCounts.get(day.key)" class="event-dot" aria-hidden="true"></span>
      </button>
    </div>

    <div class="day-agenda">
      <h3>{{ selected.slice(5).replace('-', ' 月 ') }} 日</h3>
      <p v-if="!dayEvents.length" class="empty-agenda">当天没有日程或提醒</p>
      <ul v-else class="agenda-list">
        <li v-for="item in visibleEvents" :key="item.id">
          <button type="button" @click="openEditor(item)">
            <span class="item-type">{{ item.kind === 'reminder' ? '提醒' : '日程' }}</span>
            <span class="item-title">{{ item.title }}</span>
            <time v-if="item.time">{{ item.time }}</time>
          </button>
        </li>
      </ul>
      <el-pagination v-if="dayEvents.length > pageSize" v-model:current-page="agendaPage" small
        :total="dayEvents.length" :page-size="pageSize" layout="prev, pager, next" />
    </div>

    <el-dialog v-model="editorOpen" :title="draft.id ? '编辑日程或提醒' : '添加日程或提醒'" width="min(460px, 94vw)">
      <form class="entry-form" @submit.prevent="saveEntry">
        <label>类型
          <select v-model="draft.kind">
            <option value="event">日程</option>
            <option value="reminder">提醒事项</option>
          </select>
        </label>
        <label>标题 <input v-model.trim="draft.title" required maxlength="100" /></label>
        <label>日期 <input v-model="draft.date" type="date" required /></label>
        <label>时间 <input v-model="draft.time" type="time" :required="draft.kind === 'reminder'" /></label>
        <p v-if="draft.kind === 'reminder'" class="reminder-hint">管理概览打开期间，到时会在浏览器内提醒。</p>
        <div class="editor-actions">
          <el-button v-if="draft.id" type="danger" text @click="removeEntry">删除</el-button>
          <el-button @click="editorOpen = false">取消</el-button>
          <el-button type="primary" native-type="submit">保存</el-button>
        </div>
      </form>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { getAdminUsername } from '../../store/auth'

function dateKey(date) {
  return [date.getFullYear(), date.getMonth() + 1, date.getDate()]
    .map((part, index) => index ? String(part).padStart(2, '0') : part).join('-')
}

const weekdays = ['一', '二', '三', '四', '五', '六', '日']
const today = ref(dateKey(new Date()))
const selected = ref(today.value)
const month = ref(new Date())
const monthLabel = computed(() => `${month.value.getFullYear()} 年 ${month.value.getMonth() + 1} 月`)
const username = getAdminUsername()
const storageKey = username ? `chronos.admin.calendar.${username}` : null
const items = ref(readItems())
const editorOpen = ref(false)
const draft = ref({})
const agendaPage = ref(1)
const pageSize = 3
let timer

function readItems() {
  try {
    const stored = storageKey ? JSON.parse(localStorage.getItem(storageKey) || '[]') : []
    return Array.isArray(stored) ? stored : []
  } catch {
    return []
  }
}

const monthDays = computed(() => {
  const year = month.value.getFullYear()
  const index = month.value.getMonth()
  const firstDay = new Date(year, index, 1)
  const offset = (firstDay.getDay() + 6) % 7
  return Array.from({ length: 42 }, (_, i) => {
    const date = new Date(year, index, i - offset + 1)
    return { key: dateKey(date), number: date.getDate(), inMonth: date.getMonth() === index }
  })
})

const dayCounts = computed(() => {
  const counts = new Map()
  for (const item of items.value) counts.set(item.date, (counts.get(item.date) || 0) + 1)
  return counts
})
const dayEvents = computed(() => items.value.filter(item => item.date === selected.value)
  .sort((left, right) => left.time.localeCompare(right.time) || left.title.localeCompare(right.title)))
const visibleEvents = computed(() => dayEvents.value.slice((agendaPage.value - 1) * pageSize, agendaPage.value * pageSize))

function selectDay(key) {
  selected.value = key
  agendaPage.value = 1
  const [year, index] = key.split('-').map(Number)
  if (month.value.getFullYear() !== year || month.value.getMonth() !== index - 1) {
    month.value = new Date(year, index - 1, 1)
  }
}

function moveMonth(offset) {
  selectDay(dateKey(new Date(month.value.getFullYear(), month.value.getMonth() + offset, 1)))
}

function openEditor(item) {
  draft.value = item ? { ...item } : { title: '', kind: 'event', date: selected.value, time: '' }
  editorOpen.value = true
}

function storeItems(updated) {
  try {
    if (storageKey) localStorage.setItem(storageKey, JSON.stringify(updated))
    items.value = updated
    return true
  } catch {
    ElMessage.error('无法保存日历事项，请检查浏览器存储设置')
    return false
  }
}

function saveEntry() {
  const { id, title, kind, date, time } = draft.value
  if (!title || !date || (kind === 'reminder' && !time)) return
  const current = items.value.find(item => item.id === id)
  const sameReminder = current?.kind === kind && current.date === date && current.time === time
  const entry = {
    id: id || globalThis.crypto?.randomUUID?.() || `${Date.now()}-${Math.random().toString(36).slice(2)}`,
    title, kind, date, time,
    notified: Boolean(sameReminder && current.notified),
  }
  if (!storeItems([...items.value.filter(item => item.id !== id), entry])) return
  selectDay(date)
  editorOpen.value = false
  checkReminders()
}

async function removeEntry() {
  try {
    await ElMessageBox.confirm('删除这条日历事项？', '删除事项', { type: 'warning' })
  } catch {
    return
  }
  if (!storeItems(items.value.filter(item => item.id !== draft.value.id))) return
  agendaPage.value = Math.min(agendaPage.value, Math.max(1, Math.ceil(dayEvents.value.length / pageSize)))
  editorOpen.value = false
}

function checkReminders() {
  const now = new Date()
  today.value = dateKey(now)
  const due = items.value.filter(item =>
    item.kind === 'reminder' && !item.notified && new Date(`${item.date}T${item.time}`) <= now)
  if (!due.length) return
  const ids = new Set(due.map(item => item.id))
  if (storeItems(items.value.map(item => ids.has(item.id) ? { ...item, notified: true } : item))) {
    for (const item of due) ElNotification({ title: '日程提醒', message: item.title, type: 'info' })
  }
}

function syncItems(event) {
  if (storageKey && event.key === storageKey) {
    items.value = readItems()
    agendaPage.value = Math.min(agendaPage.value, Math.max(1, Math.ceil(dayEvents.value.length / pageSize)))
  }
}

onMounted(() => {
  checkReminders()
  timer = window.setInterval(checkReminders, 15000)
  window.addEventListener('focus', checkReminders)
  window.addEventListener('storage', syncItems)
})
onBeforeUnmount(() => {
  window.clearInterval(timer)
  window.removeEventListener('focus', checkReminders)
  window.removeEventListener('storage', syncItems)
})
</script>

<style scoped>
.calendar-heading, .month-heading { display:flex; justify-content:space-between; align-items:center; gap:10px; }
.calendar-heading h2 { margin:0; font-size:17px; }
.month-heading { margin:14px 0 8px; }
.month-heading strong { font-size:14px; }
.month-actions { display:flex; gap:4px; }
.month-actions .el-button { margin:0; }
.calendar-grid { display:grid; grid-template-columns:repeat(7,minmax(0,1fr)); gap:3px; }
.weekday { color:#667a83; text-align:center; font-size:12px; padding:4px 0; }
.day-button { min-height:34px; position:relative; padding:3px 0 8px; border:1px solid transparent; border-radius:6px; background:#f5f8f8; color:#29424a; font:inherit; font-size:13px; cursor:pointer; }
.day-button.other-month { color:#667a83; background:#fff; }
.day-button.today { border-color:#7bb9ab; font-weight:700; }
.day-button.selected, .day-button:hover { color:#086653; background:#e1f2ed; }
.day-button.selected { border-color:#33917d; }
.event-dot { position:absolute; bottom:3px; left:calc(50% - 2px); width:4px; height:4px; border-radius:50%; background:#087b68; }
.day-agenda { border-top:1px solid #edf1f3; margin-top:12px; padding-top:10px; }
.day-agenda h3 { font-size:13px; margin:0; }
.empty-agenda { font-size:13px; color:#667a83; margin:8px 0 0; }
.agenda-list { list-style:none; padding:0; margin:4px 0 0; }
.agenda-list button { width:100%; display:flex; align-items:center; gap:8px; padding:5px 0; background:none; border:0; text-align:left; color:inherit; cursor:pointer; }
.agenda-list button:hover .item-title { text-decoration:underline; }
.item-type { padding:2px 5px; border-radius:4px; background:#edf6f3; color:#086653; font-size:11px; }
.item-title { flex:1; overflow:hidden; white-space:nowrap; text-overflow:ellipsis; }
.agenda-list time { color:#667a83; font-size:12px; }
.entry-form { display:grid; gap:12px; }
.entry-form label { display:grid; gap:5px; }
.entry-form input, .entry-form select { min-height:34px; box-sizing:border-box; width:100%; padding:5px 8px; border:1px solid #ccdadd; border-radius:6px; background:#fff; color:#172b34; font:inherit; }
.reminder-hint { margin:0; color:#667a83; font-size:12px; }
.editor-actions { display:flex; justify-content:flex-end; }
</style>
