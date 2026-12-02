<template>
  <main class="catering-workspace">
    <header>
      <div><h1>餐饮供应链</h1><p>{{ tenant?.name || '选择要进入的餐饮集团' }}</p></div>
      <div class="actions">
        <el-button v-if="operator" @click="router.push('/admin/organizations')">平台机构</el-button>
        <el-button v-if="operator" @click="router.push('/admin/users')">平台账号</el-button>
        <el-button @click="logout">退出登录</el-button>
      </div>
    </header>
    <section>
      <el-button v-if="tenant" text @click="openTenant(null)">返回集团列表</el-button>
      <el-tabs v-if="tenant" :model-value="mode" @tab-change="changeMode">
        <el-tab-pane v-if="tenant.role" label="经营组织" name="units" />
        <el-tab-pane v-if="canManage" label="集团成员" name="members" />
      </el-tabs>
      <div class="actions toolbar">
        <el-input v-model="keyword" clearable :placeholder="mode === 'members' ? '搜索登录账号' : '按名称或编码搜索'"
          @keydown.enter="search" @clear="search" />
        <el-button @click="search">查询</el-button>
        <el-button v-if="canCreate" type="primary" @click="startEdit()">{{ createLabel }}</el-button>
      </div>
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <el-table v-loading="loading" :data="rows" :empty-text="mode === 'tenants' ? '暂无可访问的餐饮集团' : '暂无记录'">
        <el-table-column v-if="mode !== 'members'" prop="code" label="编码" min-width="120" />
        <el-table-column v-if="mode !== 'members'" prop="name" label="名称" min-width="160" />
        <el-table-column v-if="mode === 'members'" prop="username" label="登录账号" min-width="160" />
        <el-table-column v-if="mode !== 'units'" label="集团角色" min-width="120">
          <template #default="{ row }">{{ roleLabels[row.role] || '—' }}</template>
        </el-table-column>
        <el-table-column v-if="mode === 'units'" label="类型" min-width="120">
          <template #default="{ row }">{{ unitLabels[row.type] }}</template>
        </el-table-column>
        <el-table-column v-if="mode === 'members'" label="状态" width="100">
          <template #default="{ row }">{{ row.enabled ? '启用' : '停用' }}</template>
        </el-table-column>
        <el-table-column v-if="mode !== 'units'" label="操作" width="135">
          <template #default="{ row }">
            <el-button v-if="mode === 'tenants'" link type="primary" @click="openTenant(row)">{{ row.role ? '进入集团' : '管理成员' }}</el-button>
            <el-button v-else-if="operator || row.role !== 'GROUP_ADMIN'" link type="primary" @click="startEdit(row)">编辑</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination :current-page="page" :page-size="20" :total="total" layout="total, prev, pager, next"
        @current-change="changePage" />
    </section>
    <el-dialog v-model="editing" :title="form.userId ? '编辑集团成员' : createLabel" width="min(480px, 94vw)">
      <el-form label-position="top" @submit.prevent="save">
        <template v-if="mode !== 'members'">
          <el-form-item label="编码"><el-input v-model.trim="form.code" maxlength="48" /></el-form-item>
          <el-form-item label="名称"><el-input v-model.trim="form.name" maxlength="160" /></el-form-item>
        </template>
        <el-form-item v-if="mode === 'tenants'" label="首位集团管理员的现有登录账号"><el-input v-model.trim="form.adminUsername" /></el-form-item>
        <template v-if="mode === 'members'">
          <el-form-item label="登录账号"><el-input v-model.trim="form.username" :disabled="!!form.userId" /></el-form-item>
          <el-form-item label="集团角色">
            <el-select v-model="form.role">
              <el-option v-for="role in availableRoles" :key="role" :label="roleLabels[role]" :value="role" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="form.userId" label="启用"><el-switch v-model="form.enabled" /></el-form-item>
        </template>
        <el-form-item v-if="mode === 'units'" label="类型">
          <el-select v-model="form.type">
            <el-option v-for="(label, type) in unitLabels" :key="type" :label="label" :value="type" />
          </el-select>
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="saving">保存</el-button>
      </el-form>
    </el-dialog>
  </main>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { http } from '../../api/http'
import { clearAdminTokens, getAdminRefresh } from '../../store/auth'

const router = useRouter()
const base = '/catering/tenants'
const roleLabels = { GROUP_ADMIN: '集团管理员', PROCUREMENT: '采购', WAREHOUSE: '仓库', STORE: '门店', VIEWER: '只读' }
const unitLabels = { STORE: '门店', WAREHOUSE: '仓库', CENTRAL_KITCHEN: '中央厨房' }
const tenant = ref(null)
const operator = ref(false)
const mode = ref('tenants')
const keyword = ref('')
const appliedKeyword = ref('')
const page = ref(1)
const total = ref(0)
const rows = ref([])
const error = ref('')
const loading = ref(false)
const saving = ref(false)
const editing = ref(false)
const form = ref({})
let requestVersion = 0

const groupAdmin = computed(() => tenant.value?.role === 'GROUP_ADMIN')
const canManage = computed(() => operator.value || groupAdmin.value)
const canCreate = computed(() => mode.value === 'units' ? groupAdmin.value : operator.value)
const createLabel = computed(() => ({ tenants: '新增集团', units: '新增经营组织', members: '添加平台账号' })[mode.value])
const availableRoles = computed(() => Object.keys(roleLabels).filter(role => operator.value || role !== 'GROUP_ADMIN'))
const endpoint = computed(() => tenant.value ? `${base}/${tenant.value.id}/${mode.value}` : base)

async function load() {
  const version = ++requestVersion
  loading.value = true
  error.value = ''
  const params = new URLSearchParams({ page: String(page.value - 1), size: '20', keyword: appliedKeyword.value })
  try {
    const { data } = await http.get(`${endpoint.value}?${params}`)
    if (version !== requestVersion) return
    rows.value = data.content
    total.value = data.totalElements
    if (mode.value === 'tenants') operator.value = data.operator
  } catch (cause) {
    if (version !== requestVersion) return
    rows.value = []
    total.value = 0
    error.value = cause.message
  } finally {
    if (version === requestVersion) loading.value = false
  }
}

function search() {
  appliedKeyword.value = keyword.value.trim()
  page.value = 1
  load()
}

function changePage(value) {
  page.value = value
  load()
}

function changeMode(value) {
  if (mode.value === value) return
  mode.value = value
  rows.value = []
  total.value = 0
  keyword.value = ''
  search()
}

function openTenant(row) {
  tenant.value = row
  changeMode(row ? (row.role ? 'units' : 'members') : 'tenants')
}

function startEdit(row) {
  form.value = row ? { ...row } : { role: 'VIEWER', type: 'STORE' }
  editing.value = true
}

async function save() {
  if (saving.value) return
  const { userId, username, role, enabled, code, name, adminUsername, type } = form.value
  const path = endpoint.value
  saving.value = true
  try {
    if (userId) await http.put(`${path}/${encodeURIComponent(userId)}`, { role, enabled })
    else if (mode.value === 'members') await http.post(path, { username, role })
    else if (mode.value === 'units') await http.post(path, { code, name, type })
    else await http.post(path, { code, name, adminUsername })
    editing.value = false
    await load()
  } catch {
    // The shared HTTP client displays validation and authorization errors.
  } finally {
    saving.value = false
  }
}

async function logout() {
  const refreshToken = getAdminRefresh()
  try {
    if (refreshToken) await http.post('/auth/revoke', { refreshToken })
  } finally {
    clearAdminTokens()
    await router.replace('/login')
  }
}

onMounted(load)
</script>

<style scoped>
.catering-workspace { max-width: 1120px; margin: 0 auto; padding: 36px 24px; }
header { display: flex; justify-content: space-between; gap: 16px; flex-wrap: wrap; margin-bottom: 24px; }
h1, p { margin: 0 0 8px; }
section { padding: 20px; border: 1px solid var(--el-border-color); border-radius: 12px; background: var(--el-bg-color); }
.actions { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.actions :deep(.el-button) { margin-left: 0; }
.toolbar { margin: 12px 0; }
.toolbar .el-input { width: min(100%, 260px); }
.el-pagination { margin-top: 16px; }
</style>
