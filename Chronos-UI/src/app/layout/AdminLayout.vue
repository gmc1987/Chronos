<template>
  <div class="admin-layout" :class="{ 'agent-view-open': canUseAgent && agentOpen }">
    <AdminSidebar @menus-loaded="setMenuTitles" />
    <div class="admin-content">
      <AdminTopbar :agent-open="agentOpen" :agent-available="canUseAgent" @toggle-agent="toggleAgent" />
      <nav v-if="tabs.length" ref="tabBar" class="workspace-tabs" aria-label="已打开的页面">
        <div v-for="tab in tabs" :key="tab.path" class="workspace-tab"
          :class="{ 'is-current': tab.path === currentPath }">
          <RouterLink :to="tab.location.fullPath" :title="tabTitle(tab)"
            :aria-current="tab.path === currentPath ? 'page' : undefined">
            {{ tabTitle(tab) }}
          </RouterLink>
          <button v-if="tabs.length > 1" type="button" :aria-label="`关闭${tabTitle(tab)}`"
            :title="`关闭${tabTitle(tab)}`" @click="closeTab(tab)">×</button>
        </div>
      </nav>
      <main class="admin-main">
        <KeepAlive v-for="tab in tabs" :key="tab.path">
          <AdminTabPage v-if="tab.path === currentPath" :location="tab.location" />
        </KeepAlive>
      </main>
    </div>
    <AgentWorkspaceDrawer v-if="canUseAgent" :open="agentOpen" @close="closeAgent" />
  </div>
</template>

<script setup>
import { nextTick, provide, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import AdminSidebar from './AdminSidebar.vue'
import AdminTabPage from './AdminTabPage.vue'
import AdminTopbar from './AdminTopbar.vue'
import AgentWorkspaceDrawer from '../../modules/agent/components/AgentWorkspaceDrawer.vue'
import { canUseOperationAgent } from '../../store/auth'

const router = useRouter()
const tabs = shallowRef([])
const currentPath = ref('')
const menuTitles = shallowRef(new Map())
provide('adminMenuTitles', menuTitles)
const tabBar = ref(null)
const closingTab = ref(false)

const pagePath = path => path.replace(/\/+$/, '') || '/'

function setMenuTitles(nodes) {
  const titles = new Map()
  function collect(items) {
    for (const item of items) {
      if (item.children.length) {
        collect(item.children)
      } else if (item.path) {
        const resolved = router.resolve(item.path)
        titles.set(pagePath(resolved.path), item.name)
        const redirect = resolved.matched.at(-1)?.redirect
        if (redirect && typeof redirect !== 'function') {
          titles.set(pagePath(router.resolve(redirect).path), item.name)
        }
      }
    }
  }
  collect(nodes)
  menuTitles.value = titles
}

function tabTitle(tab) {
  return menuTitles.value.get(tab.path)
    || menuTitles.value.get(tab.sourcePath)
    || tab.location.meta.title
    || (tab.path === '/admin/overview' ? '管理概览' : '页面')
}

watch(router.currentRoute, async location => {
  // The global guards run before a route reaches this workspace.
  if (!location.matched.some(record => record.path === '/admin')) return
  const path = pagePath(location.path)
  const previous = tabs.value.find(tab => tab.path === currentPath.value)
  const existing = tabs.value.find(tab => tab.path === path)
  const switching = currentPath.value !== path
  if (previous && switching) previous.scrollTop = window.scrollY
  const tab = {
    path, location,
    sourcePath: location.redirectedFrom ? pagePath(location.redirectedFrom.path) : existing?.sourcePath,
    scrollTop: existing?.scrollTop ?? 0,
  }
  tabs.value = existing ? tabs.value.map(item => item === existing ? tab : item) : [...tabs.value, tab]
  currentPath.value = path
  if (switching) {
    await nextTick()
    if (currentPath.value !== path || !tabBar.value) return
    window.scrollTo({ top: tab.scrollTop, behavior: 'instant' })
    const bar = tabBar.value
    const active = bar.querySelector('.is-current')?.getBoundingClientRect()
    if (!active) return
    const viewport = bar.getBoundingClientRect()
    if (active.left < viewport.left) bar.scrollLeft += active.left - viewport.left
    if (active.right > viewport.right) bar.scrollLeft += active.right - viewport.right
  }
}, { immediate: true })

async function closeTab(tab) {
  if (closingTab.value || tabs.value.length <= 1) return
  if (tab.path === currentPath.value) {
    const index = tabs.value.findIndex(item => item.path === tab.path)
    const neighbor = tabs.value[index + 1] ?? tabs.value[index - 1]
    closingTab.value = true
    try {
      await router.replace(neighbor.location.fullPath)
    } finally {
      closingTab.value = false
    }
    if (currentPath.value === tab.path) return
  }
  tabs.value = tabs.value.filter(item => item.path !== tab.path)
}

const canUseAgent = canUseOperationAgent()
const agentOpen = ref(canUseAgent && localStorage.getItem('chronos.agent.view.open') === 'true')
const setAgentOpen = value => { agentOpen.value = value; localStorage.setItem('chronos.agent.view.open', String(value)) }
const toggleAgent = () => setAgentOpen(!agentOpen.value)
const closeAgent = () => setAgentOpen(false)
</script>

<style scoped>
.workspace-tabs {
  position: sticky;
  top: 0;
  z-index: 5;
  display: flex;
  gap: 6px;
  overflow-x: auto;
  padding: 8px clamp(16px, 3vw, 34px);
  background: #fff;
  border-bottom: 1px solid #e2e8ec;
}
.workspace-tab {
  display: flex;
  align-items: center;
  flex: 0 0 auto;
  border: 1px solid #e2e8ec;
  border-radius: 7px;
  color: #47616d;
}
.workspace-tab.is-current {
  color: #086653;
  background: #e6f3ef;
  border-color: #b8dcd2;
}
.workspace-tab a {
  padding: 6px 10px;
  font-size: 13px;
  color: inherit;
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
}
.workspace-tab button {
  margin-right: 4px;
  border: 0;
  border-radius: 4px;
  padding: 0 5px;
  background: transparent;
  color: inherit;
  font-size: 16px;
  cursor: pointer;
}
.workspace-tab button:hover { background: #d8e9e4; }
</style>
