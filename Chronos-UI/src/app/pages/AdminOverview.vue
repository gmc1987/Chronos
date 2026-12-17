<template>
  <section class="management-overview">
    <header class="overview-heading">
      <h1>管理概览</h1>
      <RouterLink to="/portal">进入统一门户 <span aria-hidden="true">↗</span></RouterLink>
    </header>

    <div class="overview-grid">
      <AdminOverviewCalendar class="overview-card calendar-card" />

      <section class="overview-card shortcuts-card">
        <h2>快捷入口</h2>
        <div v-if="shortcuts.length" class="shortcut-list">
          <RouterLink v-for="entry in shortcuts" :key="entry.path" :to="entry.path">
            <span>{{ entry.name }}</span><span aria-hidden="true">›</span>
          </RouterLink>
        </div>
        <p v-else class="overview-empty">暂无可用快捷入口</p>
      </section>

      <section class="overview-card todo-card">
        <header class="card-heading">
          <h2>我的待办 <small v-if="tasks.total">{{ tasks.total }}</small></h2>
          <RouterLink v-if="!tasks.error" to="/portal/tasks?tab=pending">全部待办</RouterLink>
        </header>
        <p v-if="tasks.loading" class="overview-empty">正在加载待办…</p>
        <p v-else-if="tasks.error" class="overview-empty">{{ tasks.error }}</p>
        <ul v-else-if="tasks.rows.length" class="preview-list">
          <li v-for="task in tasks.rows" :key="task.id || task.taskId">
            <RouterLink :to="taskLink(task)">
              <strong>{{ task.flowName || '流程任务' }}</strong>
              <span>{{ task.nodeName || (task.claimable ? '待认领' : '待处理') }}</span>
            </RouterLink>
          </li>
        </ul>
        <p v-else class="overview-empty">暂无待办任务</p>
      </section>

      <section class="overview-card publications-card">
        <h2>通知与公告</h2>
        <div class="publication-columns">
          <section v-for="group in publications" :key="group.type">
            <header class="card-heading">
              <h3>{{ group.title }}</h3>
              <RouterLink v-if="!group.error" :to="{ path: '/portal/publications', query: { type: group.type } }">
                查看全部
              </RouterLink>
            </header>
            <p v-if="group.loading" class="overview-empty">正在加载{{ group.title }}…</p>
            <p v-else-if="group.error" class="overview-empty">{{ group.error }}</p>
            <ul v-else-if="group.rows.length" class="preview-list">
              <li v-for="item in group.rows" :key="item.id">
                <RouterLink :to="{ name: 'portal-publication-detail', params: { id: item.id } }">
                  <strong>{{ item.title }}</strong>
                  <time v-if="item.publishedAt" :datetime="item.publishedAt">{{ item.publishedAt.slice(0, 10) }}</time>
                </RouterLink>
              </li>
            </ul>
            <p v-else class="overview-empty">暂无{{ group.title }}</p>
          </section>
        </div>
      </section>
    </div>
  </section>
</template>

<script setup>
import { computed, inject, onActivated, reactive } from 'vue'
import { pendingWorkflowTasks } from '../../api/admin'
import { portalPublications } from '../../api/portal'
import AdminOverviewCalendar from './AdminOverviewCalendar.vue'

const menuTitles = inject('adminMenuTitles')
const preferredPaths = ['/admin/organizations', '/admin/directory', '/admin/roles', '/admin/users', '/admin/publications']
const shortcuts = computed(() => preferredPaths.filter(path => menuTitles?.value.has(path))
  .map(path => ({ path, name: menuTitles.value.get(path) })))

const tasks = reactive({ rows: [], total: 0, loading: true, error: '' })
const publications = reactive([
  { type: 'NOTICE', title: '通知', rows: [], loading: true, error: '' },
  { type: 'ANNOUNCEMENT', title: '公告', rows: [], loading: true, error: '' },
])

function taskLink(task) {
  if (task.claimable || !task.instanceId) return '/portal/tasks?tab=pending'
  if (task.flowCode === 'EDU_GRADEBOOK_REVIEW') return '/admin/education/score-center'
  return `/portal/workflow-instances/${encodeURIComponent(task.instanceId)}/forms`
}

async function loadPreview(state, request, label) {
  if (state.request) return
  state.request = true
  state.loading = true
  state.error = ''
  try {
    const response = await request()
    if (response?.code !== '200') throw new Error(label)
    const rows = response.data?.content ?? response.data
    state.rows = Array.isArray(rows) ? rows : []
    state.total = response.data?.totalElements ?? state.rows.length
  } catch {
    state.error = `${label}暂不可用`
  } finally {
    state.loading = false
    state.request = false
  }
}

onActivated(() => {
  void loadPreview(tasks, () => pendingWorkflowTasks({ page: 0, size: 4 }), '待办')
  for (const group of publications) {
    void loadPreview(group, () => portalPublications({ type: group.type, page: 0, size: 5 }), group.title)
  }
})
</script>

<style scoped>
.management-overview { color: #172b34; }
.overview-heading, .card-heading { display:flex; align-items:center; justify-content:space-between; gap:12px; }
.overview-heading { margin-bottom:18px; }
.overview-heading h1 { margin:0; font-size:25px; }
.overview-heading a, .card-heading a { color:#087b68; text-decoration:none; font-size:13px; white-space:nowrap; }
.overview-heading a:hover, .card-heading a:hover { text-decoration:underline; }
.overview-grid { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:16px; align-items:stretch; }
.overview-card { min-width:0; padding:18px; background:#fff; border:1px solid #e1e7eb; border-radius:14px; }
.overview-card h2 { margin:0 0 12px; font-size:17px; }
.card-heading h2, .card-heading h3 { margin:0; }
.card-heading h3 { font-size:14px; }
.card-heading small { color:#087b68; font-size:13px; margin-left:4px; }
.calendar-card { grid-column:1 / span 2; grid-row:1 / span 2; }
.shortcuts-card { grid-column:3; grid-row:1; }
.todo-card { grid-column:3; grid-row:2; }
.publications-card { grid-column:1 / -1; grid-row:3; }
.shortcut-list { display:grid; gap:6px; }
.shortcut-list a { display:flex; justify-content:space-between; gap:8px; padding:7px 10px; border-radius:6px; background:#f2f7f6; color:#245047; font-size:13px; text-decoration:none; }
.shortcut-list a:hover { background:#e6f2ee; }
.overview-empty { margin:14px 0 2px; color:#667a83; font-size:13px; }
.preview-list { margin:8px 0 0; padding:0; list-style:none; }
.preview-list li + li { border-top:1px solid #edf1f3; }
.preview-list a { display:flex; align-items:center; justify-content:space-between; gap:10px; padding:9px 0; color:inherit; text-decoration:none; font-size:13px; }
.preview-list a:hover strong { color:#087b68; text-decoration:underline; }
.preview-list strong { overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.preview-list span, .preview-list time { max-width:45%; overflow:hidden; color:#667a83; text-overflow:ellipsis; white-space:nowrap; }
.publication-columns { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:20px; }
.publication-columns section + section { border-left:1px solid #e9eef0; padding-left:20px; }
@media(max-width:1000px) {
  .overview-grid { grid-template-columns:repeat(2,minmax(0,1fr)); }
  .calendar-card { grid-column:1 / -1; grid-row:1; }
  .shortcuts-card { grid-column:1; grid-row:2; }
  .todo-card { grid-column:2; grid-row:2; }
}
@media(max-width:620px) {
  .overview-grid, .publication-columns { grid-template-columns:minmax(0,1fr); }
  .overview-grid > * { grid-column:1; grid-row:auto; }
  .publication-columns section + section { border-left:0; padding-left:0; border-top:1px solid #e9eef0; padding-top:12px; }
}
</style>
