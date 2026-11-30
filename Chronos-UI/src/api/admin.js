import { http } from './http'

const qs = (params = {}) => {
  const cleaned = Object.fromEntries(Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== ''))
  return new URLSearchParams(cleaned).toString()
}

export const adminLogin = (payload) => http.post('/auth/login', payload)
export const changeOwnPassword = (payload) => http.post('/auth/account/change-password', payload)

export const listUsers = (params) => http.get(`/admin/users/list?${qs(params)}`)
export const userDetail = (id) => http.get(`/admin/users/${id}`)
export const createUser = (payload) => http.post('/admin/users', payload)
export const updateUser = (payload) => http.put('/admin/users', payload)
export const deleteUser = (id) => http.delete(`/admin/users/${id}`)
export const userByEmployee = (employeeId) => http.get(`/admin/users/by-employee/${employeeId}`)
export const unlockUser = (userId) => http.post(`/auth/account/unlock?${qs({ userId })}`)
export const forceLogoutUser = (userId) => http.post(`/auth/account/force-logout?${qs({ userId })}`)
export const resetUserPassword = (userId, newPassword) => http.post('/auth/account/reset-password', { userId, newPassword })

export const portalAdminApplications = () => http.get('/portal/admin/applications')
export const createPortalApplication = (payload) => http.post('/portal/admin/applications', payload)
export const updatePortalApplication = (id, payload) => http.put(`/portal/admin/applications/${id}`, payload)
export const deletePortalApplication = (id) => http.delete(`/portal/admin/applications/${id}`)
export const portalAdminWidgets = () => http.get('/portal/admin/widgets')
export const createPortalWidget = (payload) => http.post('/portal/admin/widgets', payload)
export const updatePortalWidget = (id, payload) => http.put(`/portal/admin/widgets/${id}`, payload)
export const deletePortalWidget = (id) => http.delete(`/portal/admin/widgets/${id}`)

export const listRoles = (params) => http.get(`/admin/roles/list?${qs(params)}`)
export const createRole = (payload) => http.post('/admin/roles/create', payload)
export const updateRole = (payload) => http.put('/admin/roles/update', payload)
export const roleDetail = (id) => http.get(`/admin/roles/${id}/detail`)
export const deleteRole = (id) => http.delete(`/admin/roles/delete/${id}`)

export const listMenus = (params) => http.get(`/admin/menus/list?${qs(params)}`)
export const menuTree = () => http.get('/admin/menus/tree')
export const currentAdminNavigation = () => http.get('/auth/navigation')
export const createMenu = (payload) => http.post('/admin/menus', payload)
export const updateMenu = (payload) => http.put('/admin/menus', payload)
export const deleteMenu = (id) => http.delete(`/admin/menus/${id}`)

export const permissions = (params) => http.get(`/admin/permissions/list?${qs(params)}`)
export const createPermission = (payload) => http.post('/admin/permissions/create', payload)
export const updatePermission = (payload) => http.put('/admin/permissions/update', payload)
export const deletePermission = (id) => http.delete(`/admin/permissions/${id}`)
export const orgList = (params) => http.get(`/admin/organizations/list?${qs(params)}`)
export const orgOptions = () => http.get('/admin/organizations/options')
export const orgDetail = (id) => http.get(`/admin/organizations/${id}`)
export const createOrg = (payload) => http.post('/admin/organizations', payload)
export const updateOrg = (payload) => http.put('/admin/organizations', payload)
export const deleteOrg = (id) => http.delete(`/admin/organizations/${id}`)
export const orgImpact = (id) => http.get(`/admin/organizations/${id}/impact`)

export const organizationUnits = (organizationId) => http.get(`/admin/iam/organization-units?${qs({ organizationId })}`)
export const saveOrganizationUnit = (payload) => (payload.id ? http.put(`/admin/iam/organization-units/${payload.id}`, payload) : http.post('/admin/iam/organization-units', payload))
export const deleteOrganizationUnit = (id) => http.delete(`/admin/iam/organization-units/${id}`)
export const positions = (params) => http.get(`/admin/iam/positions?${qs(params)}`)
export const savePosition = (payload) => (payload.id ? http.put(`/admin/iam/positions/${payload.id}`, payload) : http.post('/admin/iam/positions', payload))
export const deletePosition = (id) => http.delete(`/admin/iam/positions/${id}`)
export const jobTitles = () => http.get('/admin/iam/job-titles')
export const saveJobTitle = (payload) => (payload.id ? http.put(`/admin/iam/job-titles/${payload.id}`, payload) : http.post('/admin/iam/job-titles', payload))
export const deleteJobTitle = (id) => http.delete(`/admin/iam/job-titles/${id}`)
export const jobLevels = (params) => http.get(`/admin/iam/job-levels?${qs(params)}`)
export const saveJobLevel = (payload) => (payload.id ? http.put(`/admin/iam/job-levels/${payload.id}`, payload) : http.post('/admin/iam/job-levels', payload))
export const deleteJobLevel = (id) => http.delete(`/admin/iam/job-levels/${id}`)
export const employees = (params) => http.get(`/admin/iam/employees?${qs(params)}`)
export const saveEmployee = (payload) => (payload.id ? http.put(`/admin/iam/employees/${payload.id}`, payload) : http.post('/admin/iam/employees', payload))
export const deleteEmployee = (id) => http.delete(`/admin/iam/employees/${id}`)
export const listBusinessNumberRules = () => http.get('/admin/iam/number-rules')
export const saveBusinessNumberRule = (payload) => http.put('/admin/iam/number-rules', payload)
export const employeeAssignments = (employeeId) => http.get(`/admin/iam/assignments?${qs({ employeeId })}`)
export const saveEmployeeAssignment = (payload) => (payload.id ? http.put(`/admin/iam/assignments/${payload.id}`, payload) : http.post('/admin/iam/assignments', payload))
export const deleteEmployeeAssignment = (id) => http.delete(`/admin/iam/assignments/${id}`)
export const downloadDirectoryImportTemplate = (type) => http.download(`/admin/iam/import/templates/${type}`)
export const importDirectoryData = (type, file, options = {}) => {
  const data = new FormData()
  data.append('file', file)
  return http.upload(`/admin/iam/import/${type}?${qs(options)}`, data)
}
export const dictTree = () => http.get('/admin/dicts/tree')
export const dictListByCode = (dictCode) => http.get(`/admin/dicts/list?${qs({ dictCode })}`)
// 业务页面只读取已配置字典，统一复用无需字典管理权限的只读接口。
// 这样普通教师、教务人员等角色也能正常加载表单下拉选项。
export const dictionaryOptions = async (dictCode) => {
  const response = await http.get(`/dicts/list?${qs({ dictCode })}`)
  return {
    ...response,
    data: (response?.data || []).filter((item) => item.status === 1)
  }
}
export const createDict = (payload) => http.post('/admin/dicts', payload)
export const updateDict = (payload) => http.put('/admin/dicts', payload)
export const deleteDict = (id) => http.delete(`/admin/dicts/${id}`)

export const auditLogs = (params) => http.get(`/admin/audit-logs?${qs(params)}`)
export const exportAuditLogs = (params) => http.download(`/admin/audit-logs/export?${qs(params)}`)

// Integration center
export const listIntegrationConnectors = (params) => http.get(`/admin/integrations/connectors?${qs(params)}`)
export const testIntegrationConnector = (id) => http.post(`/admin/integrations/connectors/${id}/test`)
export const listIntegrationSyncJobs = (params) => http.get(`/admin/integrations/jobs?${qs(params)}`)
export const triggerIntegrationSyncJob = (id) => http.post(`/admin/integrations/jobs/${id}/run`)
export const dryRunIntegrationSyncJob = (id) => http.post(`/admin/integrations/jobs/${id}/dry-run`)
export const listIntegrationRuns = (params) => http.get(`/admin/integrations/runs?${qs(params)}`)
export const listIntegrationRunErrors = (id) => http.get(`/admin/integrations/runs/${id}/errors`)
export const listIntegrationReconciliations = (id) => http.get(`/admin/integrations/runs/${id}/reconciliations`)
export const reconcileIntegrationRun = (id, payload) => http.post(`/admin/integrations/runs/${id}/reconcile`, payload)
export const listIntegrationDeadLetters = (params) => http.get(`/admin/integrations/dead-letters?${qs(params)}`)
export const replayIntegrationDeadLetter = (id) => http.post(`/admin/integrations/dead-letters/${id}/replay`)

export const customerList = (params) => http.get(`/admin/customers/list?${qs(params)}`)
export const customerDetail = (id) => http.get(`/admin/customers/${id}`)
export const createCustomer = (payload) => http.post('/admin/customers', payload)
export const updateCustomer = (payload) => http.put('/admin/customers', payload)
export const deleteCustomer = (id) => http.delete(`/admin/customers/${id}`)

export const aiModels = (params) => http.get(`/ai-model/models/list?${qs(params)}`)
export const aiModelDetail = (id) => http.get(`/ai-model/models/${id}`)
export const createAiModel = (payload) => http.post('/ai-model/models', payload)
export const updateAiModel = (payload) => http.put('/ai-model/models', payload)
export const deleteAiModel = (id) => http.delete(`/ai-model/models/${id}`)
export const aiUsageSummary = () => http.get('/ai-model/usage/summary')
export const aiUsageRecords = (params) => http.get(`/ai-model/usage/records?${qs(params)}`)
export const aiUsagePolicies = () => http.get('/ai-model/usage/policies')
export const createAiUsagePolicy = (payload) => http.post('/ai-model/usage/policies', payload)
export const updateAiUsagePolicy = (id, payload) => http.put(`/ai-model/usage/policies/${id}`, payload)

export const aiApis = (params) => http.get(`/ai-model/apis/list?${qs(params)}`)
export const aiApiDetail = (id) => http.get(`/ai-model/apis/${id}`)
export const createAiApi = (payload) => http.post('/ai-model/apis', payload)
export const updateAiApi = (payload) => http.put('/ai-model/apis', payload)
export const deleteAiApi = (id) => http.delete(`/ai-model/apis/${id}`)

export const aiAccounts = (params) => http.get(`/ai-model/accounts/list?${qs(params)}`)
export const createAiAccount = (payload) => http.post('/ai-model/accounts', payload)
export const updateAiAccount = (payload) => http.put('/ai-model/accounts', payload)
export const deleteAiAccount = (id) => http.delete(`/ai-model/accounts/${id}`)

export const apiParams = (params) => http.get(`/ai-model/api-params/list?${qs(params)}`)
export const createApiParam = (payload) => http.post('/ai-model/api-params', payload)
export const updateApiParam = (payload) => http.put('/ai-model/api-params', payload)
export const deleteApiParam = (id) => http.delete(`/ai-model/api-params/${id}`)

export const listWorkflows = (params) => http.get(`/admin/workflows/list?${qs(params)}`)
export const workflowDetail = (id) => http.get(`/admin/workflows/${id}`)
export const createWorkflow = (payload) => http.post('/admin/workflows', payload)
export const updateWorkflow = (payload) => http.put('/admin/workflows', payload)
export const deleteWorkflow = (id) => http.delete(`/admin/workflows/${id}`)
export const disableWorkflow = (id) => http.post(`/admin/workflows/${id}/disable`)
export const createWorkflowVersion = (id, version) => http.post(`/admin/workflows/${id}/versions`, { version })
export const listWorkflowVersions = (id) => http.get(`/admin/workflows/${id}/versions`)
export const compareWorkflowVersions = (id, targetId) => http.get(`/admin/workflows/${id}/compare?${qs({ targetId })}`)
export const listWorkflowAcls = (id) => http.get(`/admin/workflows/${id}/acls`)
export const createWorkflowAcl = (id, payload) => http.post(`/admin/workflows/${id}/acls`, payload)
export const deleteWorkflowAcl = (id) => http.delete(`/admin/workflow-acls/${id}`)
export const listWorkflowExecutors = () => http.get('/admin/workflow-executors')
export const validateWorkflow = (id, ai = false) => http.post(`/admin/workflows/${id}/validate?ai=${ai}`)
export const publishWorkflow = (id) => http.post(`/admin/workflows/${id}/publish`)
export const getWorkflowAiSetting = () => http.get('/admin/workflow-ai/settings')
export const updateWorkflowAiSetting = (payload) => http.put('/admin/workflow-ai/settings', payload)
export const createWorkflowByAi = (requirement) => http.post('/admin/workflow-ai/draft', { requirement })

export const listWorkflowNodes = (params) => http.get(`/admin/workflow-nodes/list?${qs(params)}`)
export const createWorkflowNode = (payload) => http.post('/admin/workflow-nodes', payload)
export const getWorkflowByProject = (params) => http.get(`/admin/workflows/by-project?${qs(params)}`)
export const getWorkflowLocks = (params) => http.get(`/admin/workflows/locks?${qs(params)}`)
export const lockWorkflowNode = (payload) => http.post('/admin/workflows/lock', payload)
export const unlockWorkflowNode = (payload) => http.post('/admin/workflows/unlock', payload)
export const updateWorkflowNode = (payload) => http.put('/admin/workflow-nodes', payload)
export const deleteWorkflowNode = (id) => http.delete(`/admin/workflow-nodes/${id}`)

export const listForms = (params) => http.get(`/admin/forms/list?${qs(params)}`)
export const listFormFields = (formId) => http.get(`/admin/form-fields/list?${qs({ formId })}`)
export const createForm = (payload) => http.post('/admin/forms', payload)
export const updateForm = (payload) => http.put('/admin/forms', payload)
export const deleteForm = (id) => http.delete(`/admin/forms/${id}`)
export const publishForm = (id) => http.post(`/admin/forms/${id}/publish`)
export const createFormVersion = (id, version) => http.post(`/admin/forms/${id}/versions`, { version })
export const listFormVersions = (id) => http.get(`/admin/forms/${id}/versions`)
export const compareFormVersions = (id, targetId) => http.get(`/admin/forms/${id}/compare?${qs({ targetId })}`)
export const createFormField = (payload) => http.post('/admin/form-fields', payload)
export const updateFormField = (payload) => http.put('/admin/form-fields', payload)
export const deleteFormField = (id) => http.delete(`/admin/form-fields/${id}`)
export const listAvailableWorkflows = () => http.get('/workflows/available')
export const getWorkflowStartForm = (id) => http.get(`/workflows/${id}/start-form`)
export const startWorkflow = (id, payload) => http.post(`/workflows/${id}/start`, payload)
export const getWorkflowRuntimeForms = (id) => http.get(`/workflow-instances/${id}/forms`)
export const getWorkflowInstanceVersion = (id) => http.get(`/workflow-instances/${id}/version`)
export const saveWorkflowRuntimeForm = (id, formId, payload) => http.put(`/workflow-instances/${id}/forms/${formId}`, payload)
export const uploadManagedFile = (file, businessType = 'WORKFLOW_FORM_DRAFT', businessId) => {
  const data = new FormData()
  data.append('file', file)
  return http.upload(`/files?${qs({ businessType, businessId })}`, data)
}
export const deleteManagedFile = (id) => http.delete(`/files/${id}`)
export const downloadManagedFile = (id) => http.download(`/files/${id}/content`)
export const pendingWorkflowTasks = (params) => http.get(`/workflow-tasks/pending?${qs(params)}`)
export const handledWorkflowTasks = (params) => http.get(`/workflow-tasks/handled?${qs(params)}`)
export const initiatedWorkflowInstances = (params) => http.get(`/workflow-instances/initiated?${qs(params)}`)
export const completeWorkflowTask = (id, payload) => http.post(`/workflow-tasks/${id}/complete`, payload)
export const batchApproveWorkflowTasks = (payload) => http.post('/workflow-tasks/batch-approve', payload)
export const rejectWorkflowTask = (id, payload) => http.post(`/workflow-tasks/${id}/reject`, payload)
export const resubmitWorkflowTask = (id, payload) => http.post(`/workflow-tasks/${id}/resubmit`, payload)
export const transferWorkflowTask = (id, payload) => http.post(`/workflow-tasks/${id}/transfer`, payload)
export const addSignWorkflowTask = (id, payload) => http.post(`/workflow-tasks/${id}/add-sign`, payload)
export const ccWorkflowTask = (id, payload) => http.post(`/workflow-tasks/${id}/cc`, payload)

// 会议中心：会议与会议室分开管理，发布时由后端完成最终冲突校验。
export const listMeetingRooms = () => http.get('/admin/education/meeting/rooms')
export const listMeetingParticipantOptions = (keyword = '') => http.get(`/admin/education/meeting/participant-options?${qs({ keyword })}`)
export const createMeetingRoom = (payload) => http.post('/admin/education/meeting/rooms', payload)
export const updateMeetingRoom = (id, payload) => http.put(`/admin/education/meeting/rooms/${id}`, payload)
export const deleteMeetingRoom = (id) => http.delete(`/admin/education/meeting/rooms/${id}`)
export const listMeetings = () => http.get('/admin/education/meetings')
export const pageMeetings = (params = {}) => http.get(`/admin/education/meetings/page?${qs(params)}`)
export const createMeeting = (payload) => http.post('/admin/education/meetings', payload)
export const listHomeSchoolBindings = (params = {}) => http.get(`/admin/education/home-school/parent-bindings?${new URLSearchParams(
  Object.entries(params).filter(([, value]) => value !== '' && value !== null && value !== undefined),
)}`)
export const pageHomeSchoolBindings = (params = {}) => http.get(`/admin/education/home-school/parent-bindings/page?${qs(params)}`)
export const createHomeSchoolBinding = (payload) => http.post('/admin/education/home-school/parent-bindings', payload)
export const invalidateHomeSchoolBinding = (id) => http.post(`/admin/education/home-school/parent-bindings/${id}/invalidate`)
export const listHomeSchoolNotices = (params = {}) => http.get(`/admin/education/home-school/notices?${new URLSearchParams(
  Object.entries(params).filter(([, value]) => value !== '' && value !== null && value !== undefined),
)}`)
export const createHomeSchoolNotice = (payload) => http.post('/admin/education/home-school/notices', payload)
export const publishHomeSchoolNotice = (id) => http.post(`/admin/education/home-school/notices/${id}/publish`)
export const createParentMeeting = (payload) => http.post('/admin/education/parent-meetings', payload)
export const listAdminParentMeetings = () => http.get('/admin/education/parent-meetings')
export const publishParentMeeting = (id) => http.post(`/admin/education/parent-meetings/${id}/publish`)
export const listParentMeetings = () => http.get('/portal/education/parent-meetings')
export const respondParentMeeting = (id, payload) => http.post(`/portal/education/parent-meetings/${id}/response`, payload)
export const createMiniProgramSchoolEntry = (payload = {}) => http.post('/api/mini-program/admin/school-entry', payload)
export const listMiniProgramSchools = () => http.get('/api/mini-program/admin/schools')
export const downloadMiniProgramSchoolEntryCode = (organizationId = '') => http.download(
  `/api/mini-program/admin/school-entry/code${organizationId ? `?organizationId=${encodeURIComponent(organizationId)}` : ''}`,
)

export const listSupervisionPlans = schoolId => http.get(`/admin/education/supervision/plans?${qs({ schoolId })}`)
export const pageSupervisionPlans = params => http.get(`/admin/education/supervision/plans/page?${qs(params)}`)
export const pageSupervisionRecords = params => http.get(`/admin/education/supervision/records/page?${qs(params)}`)
export const pageSupervisionIssues = params => http.get(`/admin/education/supervision/issues/page?${qs(params)}`)
export const supervisionPatrolTerms = schoolId => http.get(`/admin/education/supervision/patrol/terms?${qs({ schoolId })}`)
export const pageSupervisionPatrolLessons = (id, params) =>
  http.get(`/admin/education/supervision/plans/${encodeURIComponent(id)}/patrol-lessons?${qs(params)}`)
export const assignSupervisionPatrol = payload => http.post('/admin/education/supervision/assignments/patrol', payload)
export const supervisionRectification = id => http.get(`/admin/education/supervision/issues/${encodeURIComponent(id)}/rectification`)
export const pageSupervisionPatrolReport = params => http.get(`/admin/education/supervision/patrol/report?${qs(params)}`)
export const exportSupervisionPatrolReport = params => http.download(`/admin/education/supervision/patrol/report/export?${qs(params)}`)
export const createSupervisionPlan = (payload) => http.post('/admin/education/supervision/plans', payload)
export const publishSupervisionPlan = (id) => http.post(`/admin/education/supervision/plans/${id}/publish`)
export const startSupervisionPlan = (id) => http.post(`/admin/education/supervision/plans/${id}/start`)
export const completeSupervisionPlan = (id) => http.post(`/admin/education/supervision/plans/${id}/complete`)
export const archiveSupervisionPlan = (id) => http.post(`/admin/education/supervision/plans/${id}/archive`)
export const createSupervisionAssignment = (payload) => http.post('/admin/education/supervision/assignments', payload)
export const createSupervisionObservation = payload => http.post('/admin/education/supervision/assignments/observation', payload)
export const supervisionObservationTeachers = planId =>
  http.get(`/admin/education/supervision/plans/${encodeURIComponent(planId)}/observation-teachers`)
export const supervisionAssignmentSupervisors = planId =>
  http.get(`/admin/education/supervision/plans/${encodeURIComponent(planId)}/assignment-supervisors`)
export const supervisionAssignmentOfferings = planId =>
  http.get(`/admin/education/supervision/plans/${encodeURIComponent(planId)}/assignment-offerings`)
export const supervisionAssignmentSchedules = (planId, offeringId) =>
  http.get(`/admin/education/supervision/plans/${encodeURIComponent(planId)}/assignment-offerings/${encodeURIComponent(offeringId)}/schedule-options`)
export const setupSupervisionTeacher = (schoolId, body) =>
  http.post('/admin/education/supervision/setup/teachers?' + new URLSearchParams({ schoolId }), body)
export const bindSupervisionTeacher = (schoolId, body) =>
  http.post('/admin/education/supervision/setup/teacher-links?' + new URLSearchParams({ schoolId }), body)
export const createSupervisionIssue = (recordId, payload) => http.post(`/admin/education/supervision/records/${recordId}/issues`, payload)
export const listSupervisionRecords = schoolId => http.get(`/admin/education/supervision/records?${qs({ schoolId })}`)
export const listSupervisionIssues = schoolId => http.get(`/admin/education/supervision/issues?${qs({ schoolId })}`)
export const reviewSupervisionIssue = (id, payload) => http.post(`/admin/education/supervision/issues/${id}/review`, payload)
export const homeSchoolNoticeReceipts = (id) => http.get(`/admin/education/home-school/notices/${id}/receipts`)
export const pageClassGroups = (params = {}) => http.get(`/admin/education/home-school/class-groups?${qs(params)}`)
export const createClassGroup = (payload, key) => http.post('/admin/education/home-school/class-groups', payload,
  key ? { headers: { 'Idempotency-Key': key } } : undefined)
export const changeClassGroupStatus = (id, payload) => http.post(`/admin/education/home-school/class-groups/${id}/status`, payload)
export const syncClassGroup = (id, payload = {}) => http.post(`/admin/education/home-school/class-groups/${id}/sync`, payload)
export const pageClassGroupMembers = (id, params = {}) => http.get(`/admin/education/home-school/class-groups/${id}/members?${qs(params)}`)
export const addClassGroupMember = (id, payload) => http.post(`/admin/education/home-school/class-groups/${id}/members`, payload)
export const removeClassGroupMember = (id, memberId) => http.delete(`/admin/education/home-school/class-groups/${id}/members/${memberId}`)
export const pageClassGroupAudit = (id, params = {}) => http.get(`/admin/education/home-school/class-groups/${id}/audit?${qs(params)}`)
export const listParentFeedback = (params = {}) => http.get(`/admin/education/home-school/feedback?${qs(params)}`)
export const replyParentFeedback = (id, payload) => http.post(`/admin/education/home-school/feedback/${id}/reply`, payload)
export const transitionParentFeedback = (id, payload) => http.post(`/admin/education/home-school/feedback/${id}/transition`, payload)
export const listCommunicationRecords = (params = {}) => http.get(`/admin/education/home-school/communications?${qs(params)}`)
export const createCommunicationRecord = (payload) => http.post('/admin/education/home-school/communications', payload)
export const exportCommunicationRecords = () => http.download('/admin/education/home-school/communications/export')
export const updateMeeting = (id, payload) => http.put(`/admin/education/meetings/${id}`, payload)
export const deleteMeeting = (id) => http.delete(`/admin/education/meetings/${id}`)
export const publishMeeting = (id) => http.post(`/admin/education/meetings/${id}/publish`)
export const decideMeetingRoom = (id, payload) => http.post(`/admin/education/meetings/${id}/room-decision`, payload)
export const cancelMeeting = (id, payload) => http.post(`/admin/education/meetings/${id}/cancel`, payload)
export const addMeetingMaterial = (id, payload) => http.post(`/admin/education/meetings/${id}/materials`, payload)
export const deleteMeetingMaterial = (id, materialId) => http.delete(`/admin/education/meetings/${id}/materials/${materialId}`)
export const saveMeetingMinutes = (id, payload) => http.put(`/admin/education/meetings/${id}/minutes`, payload)
export const publishMeetingMinutes = (id) => http.post(`/admin/education/meetings/${id}/minutes/publish`)
export const addMeetingActionItem = (id, payload) => http.post(`/admin/education/meetings/${id}/action-items`, payload)
export const updateMeetingActionItem = (id, itemId, payload) => http.put(`/admin/education/meetings/${id}/action-items/${itemId}`, payload)
export const previewRecurringMeeting = (payload) => http.post('/admin/education/meetings/recurring/preview', payload)
export const listRecurringMeetings = () => http.get('/admin/education/meetings/recurring')
export const createRecurringMeeting = (payload) => http.post('/admin/education/meetings/recurring', payload)
export const recurringMeetingInstances = (id) => http.get(`/admin/education/meetings/${id}/series`)
export const changeRecurringMeeting = (id, payload) => http.post(`/admin/education/meetings/${id}/series/change`, payload)
export const cancelRecurringMeetingSeries = (id) => http.post(`/admin/education/meetings/${id}/series/cancel`)
export const calendarBindingStatus = () => http.get('/admin/education/calendar/binding')
export const saveCalendarBinding = (payload) => http.post('/admin/education/calendar/binding', payload)

// 成绩中心使用独立 score 路由，避免与年级管理的 grades 路由冲突。
export const listAssessmentSchemes = (params = {}) => http.get(`/admin/education/grades/schemes?${qs(params)}`)
export const getAssessmentScheme = (id) => http.get(`/admin/education/grades/schemes/${id}`)
export const listGradeOfferingOptions = () => http.get('/admin/education/grades/offerings')
export const listGradeExamSessions = (offeringId) => http.get(`/admin/education/grades/offerings/${offeringId}/exam-sessions`)
export const createAssessmentScheme = (payload) => http.post('/admin/education/grades/schemes', payload)
export const updateAssessmentScheme = (id, payload) => http.put(`/admin/education/grades/schemes/${id}`, payload)
export const publishAssessmentScheme = (id, payload = {}) => http.post(`/admin/education/grades/schemes/${id}/publish`, payload)
export const listGradebooks = (params = {}) => http.get(`/admin/education/grades/gradebooks?${qs(params)}`)
export const createGradebook = (payload) => http.post('/admin/education/grades/gradebooks', payload)
export const getGradebook = (id) => http.get(`/admin/education/grades/gradebooks/${id}`)
export const listGradebookSnapshots = (id) => http.get(`/admin/education/grades/gradebooks/${id}/snapshots`)
export const updateGradebookItems = (id, payload) => http.put(`/admin/education/grades/gradebooks/${id}/items`, payload)
export const syncGradebookExamScores = (id) => http.post(`/admin/education/grades/gradebooks/${id}/sync-exam-scores`)
export const submitGradebook = (id, payload = {}) => http.post(`/admin/education/grades/gradebooks/${id}/submit`, payload)
export const reviewGradebook = (id, params) => http.post(`/admin/education/grades/gradebooks/${id}/review?${qs(params)}`)
export const publishGradebook = (id, payload = {}) => http.post(`/admin/education/grades/gradebooks/${id}/publish`, payload)
export const exportGradebook = (id) => http.download(`/admin/education/grades/gradebooks/${id}/export`)
export const importGradebook = (id, file, dryRun = false) => {
  const data = new FormData()
  data.append('file', file)
  return http.post(`/admin/education/grades/gradebooks/${id}/import?dryRun=${dryRun}`, data)
}
export const getGradeAnalysisFilters = () => http.get('/admin/education/grade-analysis/filters')
export const getClassGradeAnalysis = (params = {}) => http.get(`/admin/education/grade-analysis/class?${qs(params)}`)
export const getGradeLevelAnalysis = (params = {}) => http.get(`/admin/education/grade-analysis/grade?${qs(params)}`)
export const getSubjectGradeAnalysis = (params = {}) => http.get(`/admin/education/grade-analysis/subject?${qs(params)}`)
export const getGradeTrendAnalysis = (params = {}) => http.get(`/admin/education/grade-analysis/trend?${qs(params)}`)
export const getKnowledgeGradeAnalysis = (params = {}) => http.get(`/admin/education/grade-analysis/knowledge?${qs(params)}`)
export const exportClassGradeAnalysis = (params = {}) => http.download(`/admin/education/grade-analysis/class/export?${qs(params)}`)
export const exportGradeLevelAnalysis = (params = {}) => http.download(`/admin/education/grade-analysis/grade/export?${qs(params)}`)
export const exportSubjectGradeAnalysis = (params = {}) => http.download(`/admin/education/grade-analysis/subject/export?${qs(params)}`)
export const exportGradeTrendAnalysis = (params = {}) => http.download(`/admin/education/grade-analysis/trend/export?${qs(params)}`)
export const exportKnowledgeGradeAnalysis = (params = {}) => http.download(`/admin/education/grade-analysis/knowledge/export?${qs(params)}`)
export const listPublishedGrades = (gradebookId) => http.get(`/admin/education/grade-production/gradebooks/${gradebookId}/published-grades`)
export const listGradeChanges = (gradebookId) => http.get(`/admin/education/grade-production/gradebooks/${gradebookId}/changes`)
export const getGradeChangeReview = (id, instanceId) => http.get(`/admin/education/grade-production/changes/${id}/review?${qs({ instanceId })}`)
export const requestGradeChange = (gradebookId, payload) => http.post(`/admin/education/grade-production/gradebooks/${gradebookId}/changes`, payload)
export const decideGradeChange = (id, payload) => http.post(`/admin/education/grade-production/changes/${id}/decision`, payload)
export const listGradeMakeups = (gradebookId) => http.get(`/admin/education/grade-production/gradebooks/${gradebookId}/makeups`)
export const registerGradeMakeup = (gradebookId, payload) => http.post(`/admin/education/grade-production/gradebooks/${gradebookId}/makeups`, payload)
export const saveGradeMakeupResult = (id, payload) => http.put(`/admin/education/grade-production/makeups/${id}/result`, payload)
export const publishGradeMakeup = (id) => http.post(`/admin/education/grade-production/makeups/${id}/publish`)
export const listGradeChangeIncidents = (params = {}) => http.get(`/admin/education/grade-change-incidents?${qs(params)}`)
export const retryGradeChangeIncident = (id) => http.post(`/admin/education/grade-change-incidents/${id}/retry`)
export const ignoreGradeChangeIncident = (id, reason) => http.post(`/admin/education/grade-change-incidents/${id}/ignore`, { reason })
export const returnWorkflowTask = (id, payload) => http.post(`/workflow-tasks/${id}/return`, payload)
export const withdrawWorkflowInstance = (id, payload) => http.post(`/workflow-instances/${id}/withdraw`, payload)
export const remindWorkflowTask = (id) => http.post(`/workflow-tasks/${id}/remind`)
export const remindWorkflowInstance = (id) => http.post(`/workflow-instances/${id}/remind`)
export const claimWorkflowTask = (id) => http.post(`/workflow-tasks/${id}/claim`)
export const unclaimWorkflowTask = (id) => http.post(`/workflow-tasks/${id}/unclaim`)
export const listWorkflowDelegations = (params) => http.get(`/workflow-delegations?${qs(params)}`)
export const createWorkflowDelegation = (payload) => http.post('/workflow-delegations', payload)
export const deleteWorkflowDelegation = (id) => http.delete(`/workflow-delegations/${id}`)
export const listWorkflowNotifications = (params) => http.get(`/workflow-notifications?${qs(params)}`)
export const readWorkflowNotification = (id) => http.post(`/workflow-notifications/${id}/read`)
export const workflowNotificationUnreadCount = () => http.get('/workflow-notifications/unread-count')
export const readAllWorkflowNotifications = () => http.post('/workflow-notifications/read-all')
export const listDeadWorkflowOutbox = (params) => http.get(`/admin/workflow-outbox/dead?${qs(params)}`)
export const retryWorkflowOutbox = (id) => http.post(`/admin/workflow-outbox/${id}/retry`)
export const ignoreWorkflowOutbox = (id) => http.post(`/admin/workflow-outbox/${id}/ignore`)
// 教育领域事件使用独立 Outbox；管理入口与流程消息并列展示，但不能混用重试接口。
export const listDeadEducationOutbox = (params) => http.get(`/admin/education/domain-outbox/dead?${qs(params)}`)
export const retryEducationOutbox = (id) => http.post(`/admin/education/domain-outbox/${id}/retry`)
export const ignoreEducationOutbox = (id) => http.post(`/admin/education/domain-outbox/${id}/ignore`)
// 成绩发布事件由独立的跨系统 Outbox 投递，使用单独接口避免与错题内部事件混淆。
export const listDeadGradeOutbox = (params) => http.get(`/admin/education/grade-domain-outbox/dead?${qs(params)}`)
export const retryGradeOutbox = (id) => http.post(`/admin/education/grade-domain-outbox/${id}/retry`)
export const ignoreGradeOutbox = (id) => http.post(`/admin/education/grade-domain-outbox/${id}/ignore`)
export const listWorkflowIncidents = (status = 'OPEN', params) => http.get(`/admin/workflow-incidents?${qs({ status, ...params })}`)
export const retryWorkflowIncident = (id) => http.post(`/admin/workflow-incidents/${id}/retry`)
export const skipWorkflowIncident = (id, payload) => http.post(`/admin/workflow-incidents/${id}/skip`, payload)
export const terminateWorkflowIncident = (id, payload) => http.post(`/admin/workflow-incidents/${id}/terminate`, payload)
export const listWorkflowExecutions = (instanceId) => http.get(`/admin/workflow-executions?${qs({ instanceId })}`)
export const workflowMonitor = () => http.get('/admin/workflows/monitor')
export const workflowOperationsHealth = () => http.get('/admin/workflow-operations/health')
export const workflowRecoveryCheck = () => http.get('/admin/workflow-operations/recovery-check')
export const exportWorkflowArchivePackage = (id) => http.get(`/admin/workflow-instances/${id}/archive-package`)
export const listWorkflowFormRevisions = (instanceId, formId, nodeKey) =>
  http.get(`/admin/workflow-instances/${encodeURIComponent(instanceId)}/forms/${encodeURIComponent(formId)}/revisions?${qs({ nodeKey })}`)
export const workflowDirectoryUsers = () => http.get('/workflow-directory/users')

// 通知公告管理
export const listPublications = (params) => http.get(`/admin/publications?${qs(params)}`)
export const publicationDetail = (id) => http.get(`/admin/publications/${id}`)
export const createPublication = (payload) => http.post('/admin/publications', payload)
export const updatePublication = (id, payload) => http.put(`/admin/publications/${id}`, payload)
export const deletePublication = (id) => http.delete(`/admin/publications/${id}`)
export const publishPublication = (id) => http.post(`/admin/publications/${id}/publish`)
export const withdrawPublication = (id) => http.post(`/admin/publications/${id}/withdraw`)
export const submitPublication = (id) => http.post(`/admin/publications/${id}/submit`)
export const approvePublication = (id, comment) => http.post(`/admin/publications/${id}/approve`, { comment })
export const rejectPublication = (id, comment) => http.post(`/admin/publications/${id}/reject`, { comment })
export const publicationStatistics = (id) => http.get(`/admin/publications/${id}/statistics`)
export const publicationUnreadUsers = (id, params) => http.get(`/admin/publications/${id}/statistics/unread-users?${qs(params)}`)
export const publicationVersions = (id) => http.get(`/admin/publications/${id}/versions`)
export const restorePublicationVersion = (id, versionNo) => http.post(`/admin/publications/${id}/versions/${versionNo}/restore`)
export const remindUnreadPublication = (id) => http.post(`/admin/publications/${id}/remind-unread`)
export const uploadPublicationAttachment = (id, file, primaryContent = false) => {
  const data = new FormData()
  data.append('file', file)
  return http.upload(`/admin/publications/${id}/attachments?primaryContent=${primaryContent}`, data)
}
export const downloadAdminPublicationAttachment = (id) => http.download(`/admin/publications/attachments/${id}`)
export const deletePublicationAttachment = (id) => http.delete(`/admin/publications/attachments/${id}`)
export const listNotificationTemplates = (params) => http.get(`/admin/message/templates?${qs(params)}`)
export const createNotificationTemplate = (payload) => http.post('/admin/message/templates', payload)
export const updateNotificationTemplate = (id, payload) => http.put(`/admin/message/templates/${id}`, payload)
export const deleteNotificationTemplate = (id) => http.delete(`/admin/message/templates/${id}`)
export const listNotificationChannelPolicies = () => http.get('/admin/message/channel-policies')
export const saveNotificationChannelPolicy = (channel, payload) => http.put(`/admin/message/channel-policies/${channel}`, payload)
export const notificationMonitor = () => http.get('/admin/message/monitor')
export const listDeadPublicationDeliveries = (params) => http.get(`/admin/message/deliveries/dead?${qs(params)}`)
export const retryPublicationDelivery = (id) => http.post(`/admin/message/deliveries/${id}/retry`)
export const archivePublication = (id, archived = true) => http.post(`/admin/publications/${id}/archive?archived=${archived}`)

// 教育行业：走班排课
export const listCourseOfferings = (semesterCode, params) => http.get(`/admin/education/course-offerings?${qs({ semesterCode, ...params })}`)
export const listExamSessionOfferings = (planId, sessionId) => http.get(`/admin/education/exam/plans/${planId}/sessions/${sessionId}/offerings`)
export const updateExamSessionOfferings = (planId, sessionId, payload) => http.put(`/admin/education/exam/plans/${planId}/sessions/${sessionId}/offerings`, payload)
export const createCourseOffering = (payload) => http.post('/admin/education/course-offerings', payload)
export const updateCourseOffering = (id, payload) => http.put(`/admin/education/course-offerings/${id}`, payload)
export const deleteCourseOffering = (id) => http.delete(`/admin/education/course-offerings/${id}`)
export const getCombinedOffering = (id) => http.get(`/admin/education/course-offerings/${id}/combined-classes`)
export const configureCombinedOffering = (id, administrativeClassIds) =>
  http.put(`/admin/education/course-offerings/${id}/combined-classes`, {
    administrativeClassIds
  })
export const syncCombinedOffering = (id) => http.post(`/admin/education/course-offerings/${id}/combined-classes/sync`)
export const deleteCombinedOffering = (id) => http.delete(`/admin/education/course-offerings/${id}/combined-classes`)
export const listClassrooms = (params) => http.get(`/admin/education/classrooms?${qs(params)}`)
export const listScheduleDimensionOptions = (semesterCode, organizationId) =>
  http.get(`/admin/education/schedule-dimension-options?${qs({ semesterCode, organizationId })}`)
export const listScheduleStudentOptions = (params) =>
  http.get(`/admin/education/schedule-student-options?${qs(params)}`)
export const createClassroom = (payload) => http.post('/admin/education/classrooms', payload)
export const updateClassroom = (id, payload) => http.put(`/admin/education/classrooms/${id}`, payload)
export const deleteClassroom = (id) => http.delete(`/admin/education/classrooms/${id}`)
export const listClassSchedule = (semesterCode, dimension = 'ALL', targetId, organizationId) => http.get(`/admin/education/schedules?${qs({ semesterCode, dimension, targetId, organizationId })}`)
export const createScheduleEntry = (payload) => http.post('/admin/education/schedules', payload)
export const updateScheduleEntry = (id, payload) => http.put(`/admin/education/schedules/${id}`, payload)
export const deleteScheduleEntry = (id) => http.delete(`/admin/education/schedules/${id}`)
export const downloadScheduleImportTemplate = () => http.download('/admin/education/schedules/import-template')
export const importClassSchedule = (semesterCode, file, dryRun = false) => {
  const data = new FormData()
  data.append('file', file)
  return http.upload(`/admin/education/schedules/import?${qs({ semesterCode, dryRun })}`, data)
}
export const exportClassSchedule = (semesterCode, dimension = 'ALL', targetId, organizationId) => http.download(`/admin/education/schedules/export?${qs({ semesterCode, dimension, targetId, organizationId })}`)
export const getScheduleQualityAnalysis = (semesterCode) => http.get(`/admin/education/schedules/quality-analysis?${qs({ semesterCode })}`)
export const listCourseAdjustmentIncidents = (params) => http.get(`/admin/education/course-adjustment-incidents?${qs(params)}`)
export const retryCourseAdjustmentIncident = (id) => http.post(`/admin/education/course-adjustment-incidents/${id}/retry`)
export const batchRetryCourseAdjustmentIncidents = (ids) =>
  http.post('/admin/education/course-adjustment-incidents/batch-retry', {
    ids
  })
export const listScheduleVersions = (semesterCode) => http.get(`/admin/education/schedule-versions?${qs({ semesterCode })}`)
export const publishScheduleVersion = (semesterCode) => http.post(`/admin/education/schedule-versions/publish?${qs({ semesterCode })}`)
export const rollbackScheduleVersion = (id) => http.post(`/admin/education/schedule-versions/${id}/rollback`)
export const previewSchedulePublication = (semesterCode) => http.get(`/admin/education/schedule-versions/publication-preview?${qs({ semesterCode })}`)
export const listScheduleCandidates = (semesterCode) => http.get(`/admin/education/schedule-candidates?${qs({ semesterCode })}`)
export const compareScheduleCandidates = (ids) => http.get(`/admin/education/schedule-candidates/compare?${qs({ ids })}`)
export const generateScheduleCandidates = (payload) => http.post('/admin/education/schedule-candidates/generate', payload)
export const previewScheduleCandidate = (id) => http.get(`/admin/education/schedule-candidates/${id}/preview`)
export const applyScheduleCandidate = (id) => http.post(`/admin/education/schedule-candidates/${id}/apply`)
export const discardScheduleCandidate = (id) => http.post(`/admin/education/schedule-candidates/${id}/discard`)
export const listAcademicTerms = (params) => http.get(`/admin/education/terms?${qs(params)}`)
export const importAcademicHolidays = (payload) => http.post('/admin/education/holidays/import', payload)
export const createAcademicTerm = (payload) => http.post('/admin/education/terms', payload)
export const updateAcademicTerm = (id, payload) => http.put(`/admin/education/terms/${id}`, payload)
export const academicTermArchiveReadiness = (id) => http.get(`/admin/education/terms/${id}/archive-readiness`)
export const archiveAcademicTerm = (id) => http.post(`/admin/education/terms/${id}/archive`)
export const listAcademicCalendarDays = (termId, organizationId) => http.get(`/admin/education/calendar-days?${qs({ termId, organizationId })}`)
export const importAcademicCalendarDays = (payload) => http.post('/admin/education/calendar-days/import', payload)
export const createAcademicCalendarDay = (payload) => http.post('/admin/education/calendar-days', payload)
export const updateAcademicCalendarDay = (id, payload) => http.put(`/admin/education/calendar-days/${id}`, payload)
export const deleteAcademicCalendarDay = (id) => http.delete(`/admin/education/calendar-days/${id}`)
export const listBellSchedules = (termId) => http.get(`/admin/education/bell-schedules?${qs({ termId })}`)
export const createBellSchedule = (payload) => http.post('/admin/education/bell-schedules', payload)
export const updateBellSchedule = (id, payload) => http.put(`/admin/education/bell-schedules/${id}`, payload)
export const deleteBellSchedule = (id) => http.delete(`/admin/education/bell-schedules/${id}`)
export const createBellPeriod = (payload) => http.post('/admin/education/bell-periods', payload)
export const updateBellPeriod = (id, payload) => http.put(`/admin/education/bell-periods/${id}`, payload)
export const deleteBellPeriod = (id) => http.delete(`/admin/education/bell-periods/${id}`)
export const getAcademicTermProgress = (termCode) => http.get(`/admin/education/term-progress?${qs({ termCode })}`)
export const listTeacherTimeConstraints = (semesterCode) => http.get(`/admin/education/teacher-time-constraints?${qs({ semesterCode })}`)
export const createTeacherTimeConstraint = (payload) => http.post('/admin/education/teacher-time-constraints', payload)
export const updateTeacherTimeConstraint = (id, payload) => http.put(`/admin/education/teacher-time-constraints/${id}`, payload)
export const deleteTeacherTimeConstraint = (id) => http.delete(`/admin/education/teacher-time-constraints/${id}`)
export const listClassroomUnavailableSlots = (semesterCode) => http.get(`/admin/education/classroom-unavailable-slots?${qs({ semesterCode })}`)
export const createClassroomUnavailableSlot = (payload) => http.post('/admin/education/classroom-unavailable-slots', payload)
export const updateClassroomUnavailableSlot = (id, payload) => http.put(`/admin/education/classroom-unavailable-slots/${id}`, payload)
export const deleteClassroomUnavailableSlot = (id) => http.delete(`/admin/education/classroom-unavailable-slots/${id}`)
export const listTeachingHours = params => http.get(`/admin/education/teaching-hours?${qs(params)}`)
export const listTeachingHoursHistory = params => http.get(`/admin/education/teaching-hours/history?${qs(params)}`)
export const confirmTeachingHours = payload => http.post('/admin/education/teaching-hours/confirmations', payload)
export const previewTeachingSuspension = selection => http.post('/admin/education/teaching-suspensions/preview', selection)
export const applyTeachingSuspension = command => http.post('/admin/education/teaching-suspensions/apply', command)
export const waiveSuspensionMakeup = id => http.post(`/admin/education/schedule-date-exceptions/${id}/waive-makeup`)
export const listScheduleOccurrences = (semesterCode, date, organizationId, filters = {}) => http.get(`/admin/education/schedule-occurrences?${qs({ semesterCode, date, organizationId, ...filters })}`)
export const listSchedulePendingMakeups = (semesterCode, organizationId) => http.get(`/admin/education/schedule-pending-makeups?${qs({ semesterCode, organizationId })}`)
export const listSchedulePendingSubstitutions = (semesterCode, organizationId) => http.get(`/admin/education/schedule-pending-substitutions?${qs({ semesterCode, organizationId })}`)
export const listScheduleDateExceptions = (semesterCode, startDate, endDate) => http.get(`/admin/education/schedule-date-exceptions?${qs({ semesterCode, startDate, endDate })}`)
export const createScheduleDateException = (payload) => http.post('/admin/education/schedule-date-exceptions', payload)
export const updateScheduleDateException = (id, payload) => http.put(`/admin/education/schedule-date-exceptions/${id}`, payload)
export const cancelScheduleDateException = (id) => http.delete(`/admin/education/schedule-date-exceptions/${id}`)
export const listScheduleDateExceptionHistory = (semesterCode, organizationId) => http.get(`/admin/education/schedule-date-exceptions/history?${qs({ semesterCode, organizationId })}`)
export const restoreScheduleDateException = (id) => http.post(`/admin/education/schedule-date-exceptions/${id}/restore`)
export const listEducationGradeOptions = () => http.get('/admin/education/grades/options')
export const listEducationGrades = (params) => http.get(`/admin/education/grades?${qs(params)}`)
export const createEducationGrade = (payload) => http.post('/admin/education/grades', payload)
export const updateEducationGrade = (id, payload) => http.put(`/admin/education/grades/${id}`, payload)
export const deleteEducationGrade = (id) => http.delete(`/admin/education/grades/${id}`)
export const listEducationSubjects = (params) => http.get(`/admin/education/subjects?${qs(params)}`)
export const createEducationSubject = (payload) => http.post('/admin/education/subjects', payload)
export const updateEducationSubject = (id, payload) => http.put(`/admin/education/subjects/${id}`, payload)
export const deleteEducationSubject = (id) => http.delete(`/admin/education/subjects/${id}`)
export const listCourseCatalog = (params) => http.get(`/admin/education/courses?${qs(params)}`)
export const createCourseCatalog = (payload) => http.post('/admin/education/courses', payload)
export const updateCourseCatalog = (id, payload) => http.put(`/admin/education/courses/${id}`, payload)
export const listEducationMajors = (params) => http.get(`/admin/education/majors?${qs(params)}`)
export const createEducationMajor = (payload) => http.post('/admin/education/majors', payload)
export const updateEducationMajor = (id, payload) => http.put(`/admin/education/majors/${id}`, payload)
export const deleteEducationMajor = (id) => http.delete(`/admin/education/majors/${id}`)
export const listAdministrativeClasses = (params) => http.get(`/admin/education/administrative-classes?${qs(params)}`)
export const listHeadTeacherCandidates = (params) => http.get(`/admin/education/administrative-classes/head-teacher-candidates?${qs(params)}`)
export const createAdministrativeClass = (payload) => http.post('/admin/education/administrative-classes', payload)
export const updateAdministrativeClass = (id, payload) => http.put(`/admin/education/administrative-classes/${id}`, payload)
export const deleteAdministrativeClass = (id) => http.delete(`/admin/education/administrative-classes/${id}`)
export const listEducationStudents = (params) => http.get(`/admin/education/students?${qs(params)}`)
export const lookupEducationStudents = (ids) => http.get(`/admin/education/students/lookup?${qs({ ids: ids.join(',') })}`)
export const exportEducationStudents = () => http.download('/admin/education/students/export')
export const createEducationStudent = (payload) => http.post('/admin/education/students', payload)
export const updateEducationStudent = (id, payload) => http.put(`/admin/education/students/${id}`, payload)
export const listAdmissionCandidates = (params) => http.get(`/admin/education/admissions?${qs(params)}`)
export const createAdmissionCandidate = (payload) => http.post('/admin/education/admissions', payload)
export const updateAdmissionCandidate = (id, payload) => http.put(`/admin/education/admissions/${id}`, payload)
export const reviewAdmissionCandidate = (id, payload) => http.post(`/admin/education/admissions/${id}/review`, payload)
export const enrollAdmissionCandidate = (id, payload) => http.post(`/admin/education/admissions/${id}/enroll`, payload)
export const handoverAdmissionAccount = (id, password) => http.post(`/admin/education/admissions/${id}/handover`, { password })
export const updateAdmissionRegistration = (id, payload) => http.post(`/admin/education/admissions/${id}/registration`, payload)
export const downloadAdmissionImportTemplate = () => http.download('/admin/education/admissions/import-template')
export const importAdmissionCandidates = (file, dryRun = true, organizationId) => { const data = new FormData(); data.append('file', file); return http.upload(`/admin/education/admissions/import?${qs({ dryRun, organizationId })}`, data) }
export const batchAssignAdmissionClasses = payload => http.post('/admin/education/admissions/batch/class-assignment', payload)
export const batchReviewAdmissions = payload => http.post('/admin/education/admissions/batch/review', payload)
export const batchEnrollAdmissions = payload => http.post('/admin/education/admissions/batch/enroll', payload)
export const generateOfferingsFromAssignments = payload => http.post('/admin/education/course-offerings/generate-from-assignments', payload)
export const listStudentStatusChanges = (studentId, params = {}) => http.get(`/admin/education/student-status-changes?${qs({ studentId, ...params })}`)
export const cancelStudentStatusChange = (id) => http.post(`/admin/education/student-status-changes/${id}/cancel`)
export const requestStudentStatusChange = (studentId, payload) => http.post(`/admin/education/student-status-changes/${studentId}`, payload)
export const approveStudentStatusChange = (id, comment = '') =>
  http.post(`/admin/education/student-status-changes/${id}/approve`, {
    comment
  })
export const rejectStudentStatusChange = (id, comment) =>
  http.post(`/admin/education/student-status-changes/${id}/reject`, {
    comment
  })
export const listEducationTeachers = (params) => http.get(`/admin/education/teachers?${qs(params)}`)

// 考试计划、考场与监考排班共用同一组考试中心业务接口。
export const listExamPlans = (semesterCode) => http.get(`/admin/education/exam/plans?${qs({ semesterCode })}`)
export const createExamPlan = (payload) => http.post('/admin/education/exam/plans', payload)
export const updateExamPlan = (id, payload) => http.put(`/admin/education/exam/plans/${id}`, payload)
export const deleteExamPlan = (id) => http.delete(`/admin/education/exam/plans/${id}`)
export const listExamSessions = (planId) => http.get(`/admin/education/exam/plans/${planId}/sessions`)
export const createExamSession = (planId, payload) => http.post(`/admin/education/exam/plans/${planId}/sessions`, payload)
export const updateExamSession = (planId, id, payload) => http.put(`/admin/education/exam/plans/${planId}/sessions/${id}`, payload)
export const deleteExamSession = (planId, id) => http.delete(`/admin/education/exam/plans/${planId}/sessions/${id}`)
export const listExamRooms = (sessionId) => http.get(`/admin/education/exam/sessions/${sessionId}/rooms`)
export const createExamRoom = (sessionId, payload) => http.post(`/admin/education/exam/sessions/${sessionId}/rooms`, payload)
export const deleteExamRoom = (sessionId, id) => http.delete(`/admin/education/exam/sessions/${sessionId}/rooms/${id}`)
export const listExamCandidates = (roomId) => http.get(`/admin/education/exam/rooms/${roomId}/candidates`)
export const listExamSeatCandidates = (sessionId) => http.get(`/admin/education/exam/sessions/${sessionId}/seat-candidates`)
export const applyExamSeatCandidate = (sessionId, command) => http.post(`/admin/education/exam/sessions/${sessionId}/seat-candidates/apply`, command)
export const addExamCandidates = (roomId, studentIds) => http.post(`/admin/education/exam/rooms/${roomId}/candidates`, { studentIds })
export const addExamClassCandidates = (roomId, administrativeClassId) => http.post(`/admin/education/exam/rooms/${roomId}/class-candidates?${qs({ administrativeClassId })}`)
export const removeExamCandidate = (roomId, id) => http.delete(`/admin/education/exam/rooms/${roomId}/candidates/${id}`)
export const listExamInvigilators = (roomId) => http.get(`/admin/education/exam/rooms/${roomId}/invigilators`)
export const removeExamInvigilator = (roomId, id) => http.delete(`/admin/education/exam/rooms/${roomId}/invigilators/${id}`)
export const listAvailableInvigilators = (roomId) => http.get(`/admin/education/exam/rooms/${roomId}/available-teachers`)
export const assignExamInvigilator = (roomId, payload) => http.post(`/admin/education/exam/rooms/${roomId}/invigilators`, payload)
export const autoAssignExamInvigilators = (planId) => http.post(`/admin/education/exam/plans/${planId}/auto-invigilation`)
export const previewExamConflicts = (planId) => http.get(`/admin/education/exam/plans/${planId}/conflicts`)
export const publishExamPlan = (planId) => http.post(`/admin/education/exam/plans/${planId}/publish`)
export const previewExamSuspensionImpacts = (planId, scopeMode) => http.get(`/admin/education/exam/plans/${planId}/suspension-impacts?${qs({ scopeMode })}`)
export const listExamSuspensionRequests = (planId) => http.get(`/admin/education/exam/plans/${planId}/suspension-requests`)
export const listExamSuspensionItems = (requestId) => http.get(`/admin/education/exam/suspension-requests/${requestId}/items`)
export const requestExamSuspension = (planId, payload) => http.post(`/admin/education/exam/plans/${planId}/suspension-requests`, payload)
export const decideExamSuspension = (requestId, approve) =>
  http.post(`/admin/education/exam/suspension-requests/${requestId}/decide`, {
    approve
  })
export const listExamPublishedChanges = (planId) => http.get(`/admin/education/exam/plans/${planId}/published-changes`)
export const requestExamPublishedChange = (planId, payload) => http.post(`/admin/education/exam/plans/${planId}/published-changes`, payload)
export const decideExamPublishedChange = (changeId, approve) =>
  http.post(`/admin/education/exam/published-changes/${changeId}/decide`, {
    approve
  })
export const listInvigilationChanges = organizationId => http.get(`/admin/education/exam/invigilation-changes?${qs({ organizationId })}`)
export const requestInvigilationChange = (id, payload) => http.post(`/admin/education/exam/invigilations/${id}/change-requests`, payload)
export const decideInvigilationChange = (id, payload) => http.post(`/admin/education/exam/invigilation-changes/${id}/decide`, payload)
export const emergencyInvigilationChange = (id, payload) => http.post(`/admin/education/exam/invigilations/${id}/emergency-change`, payload)
export const listExamStandbys = (sessionId) => http.get(`/admin/education/exam/sessions/${sessionId}/standbys`)
export const addExamStandby = (roomId, teacherId) => http.post(`/admin/education/exam/rooms/${roomId}/standbys?${qs({ teacherId })}`)
export const markExamInvigilatorAbsent = (id) => http.post(`/admin/education/exam/invigilations/${id}/mark-absent`)
export const listExamTeacherQualifications = (teacherId) => http.get(`/admin/education/exam/teachers/${teacherId}/qualifications`)
export const addExamTeacherQualification = (teacherId, subjectId) => http.post(`/admin/education/exam/teachers/${teacherId}/qualifications/${subjectId}`)
export const removeExamTeacherQualification = (teacherId, subjectId) => http.delete(`/admin/education/exam/teachers/${teacherId}/qualifications/${subjectId}`)
export const listExamPaperItems = (sessionId) => http.get(`/admin/education/exam/sessions/${sessionId}/paper-items`)
export const listAvailableExamPaperQuestions = (sessionId) => http.get(`/admin/education/exam/paper-questions?sessionId=${encodeURIComponent(sessionId)}`)
export const createExamPaperItem = (sessionId, payload) => http.post(`/admin/education/exam/sessions/${sessionId}/paper-items`, payload)
export const deleteExamPaperItem = (sessionId, itemId) => http.delete(`/admin/education/exam/sessions/${sessionId}/paper-items/${itemId}`)
export const listExamItemScores = (sessionId, itemId) => http.get(`/admin/education/exam/sessions/${sessionId}/paper-items/${itemId}/scores`)
export const saveExamItemScore = (sessionId, itemId, payload) => http.put(`/admin/education/exam/sessions/${sessionId}/paper-items/${itemId}/scores`, payload)
export const saveExamItemScoresBatch = (sessionId, itemId, rows) => http.put(`/admin/education/exam/sessions/${sessionId}/paper-items/${itemId}/scores/batch`, rows)
export const confirmExamScores = (sessionId) => http.post(`/admin/education/exam/sessions/${sessionId}/scores/confirm`)
export const publishExamScores = (sessionId) => http.post(`/admin/education/exam/sessions/${sessionId}/scores/publish`)
export const getExamPaperAnalysis = (sessionId) => http.get(`/admin/education/exam/sessions/${sessionId}/paper-analysis`)
export const createEducationTeacher = (payload) => http.post('/admin/education/teachers', payload)
export const updateEducationTeacher = (id, payload) => http.put(`/admin/education/teachers/${id}`, payload)
export const bindEducationTeacherAccount = (id) => http.post(`/admin/education/teachers/${id}/account`)
export const unbindEducationTeacherAccount = (id) => http.delete(`/admin/education/teachers/${id}/account`)
export const listTeacherEmploymentChanges = (teacherId, params = {}) => http.get(`/admin/education/teacher-employment-changes?${qs({ teacherId, ...params })}`)
export const registerTeacherEmploymentChange = (teacherId, payload) => http.post(`/admin/education/teacher-employment-changes/${teacherId}`, payload)
export const cancelTeacherEmploymentChange = (id) => http.post(`/admin/education/teacher-employment-changes/${id}/cancel`)
export const leaveStatistics = (startDate, endDate) => http.get(`/admin/education/leaves/statistics?${qs({ startDate, endDate })}`)
export const pendingLeaveCancellations = () => http.get('/admin/education/leaves/cancellations')
export const decideLeaveCancellation = (id, payload) => http.post(`/admin/education/leaves/${id}/cancellation-decision`, payload)
export const adjustStaffLeaveBalance = (employeeId, payload) => http.post(`/admin/education/leave-balances/${employeeId}/adjust`, payload)
export const staffLeaveBalances = (employeeId, year) => http.get(`/admin/education/leave-balances/${employeeId}?${qs({ year })}`)
export const staffLeaveBalanceAdjustments = (employeeId, year) => http.get(`/admin/education/leave-balances/${employeeId}/adjustments?${qs({ year })}`)
export const approvedStaffLeaves = (params) => http.get(`/admin/education/attendance/approved-leaves?${qs(params)}`)
export const businessTripConfiguration = () => http.get('/admin/collaboration/business-trip/config')
export const updateBusinessTripConfiguration = payload => http.put('/admin/collaboration/business-trip/config', payload)
export const approvedBusinessTrips = params => http.get(`/admin/collaboration/attendance/approved-business-trips?${qs(params)}`)
export const deleteEducationTeacher = (id) => http.delete(`/admin/education/teachers/${id}`)
export const listEducationParents = (params) => http.get(`/admin/education/parents?${qs(params)}`)
export const createEducationParent = (payload) => http.post('/admin/education/parents', payload)
export const updateEducationParent = (id, payload) => http.put(`/admin/education/parents/${id}`, payload)
export const deleteEducationParent = (id) => http.delete(`/admin/education/parents/${id}`)
export const listEducationDataMetrics = () => http.get('/admin/education/data-center/metrics')
export const getEducationDataDashboard = (dashboard, date, campusId) =>
  http.get(`/admin/education/data-center/dashboards/${dashboard}?date=${encodeURIComponent(date)}${campusId ? `&campusId=${encodeURIComponent(campusId)}` : ''}`)
export const createEducationDataSnapshot = (date, campusId) =>
  http.post(`/admin/education/data-center/snapshots?date=${encodeURIComponent(date)}${campusId ? `&campusId=${encodeURIComponent(campusId)}` : ''}`)
export const requestEducationDataReport = (payload) => http.post('/admin/education/data-center/reports', payload)
export const listEducationDataReports = () => http.get('/admin/education/data-center/reports')
export const retryEducationDataReport = (id) => http.post(`/admin/education/data-center/reports/${id}/retry`)
export const downloadEducationDataReport = (id) => http.download(`/admin/education/data-center/reports/${id}/download`)
export const getEducationDataEventReconciliation = () => http.get('/admin/education/data-center/events/reconciliation')
export const listEducationDataEventFailures = () => http.get('/admin/education/data-center/events/failures')
export const retryEducationDataEvent = (channel, id) =>
  http.post(`/admin/education/data-center/events/${encodeURIComponent(channel)}/${encodeURIComponent(id)}/retry`)
export const listEducationQualityIssues = (status) => http.get(`/admin/education/data-center/quality-issues${status ? `?status=${encodeURIComponent(status)}` : ''}`)
export const scanEducationQualityIssues = (date, campusId) =>
  http.post(`/admin/education/data-center/quality-issues/scan?date=${encodeURIComponent(date)}${campusId ? `&campusId=${encodeURIComponent(campusId)}` : ''}`)
export const createEducationQualityIssue = (payload) => http.post('/admin/education/data-center/quality-issues', payload)
export const transitionEducationQualityIssue = (id, status, resolution) =>
  http.put(`/admin/education/data-center/quality-issues/${id}?status=${encodeURIComponent(status)}`, { resolution })
export const listStudentGuardians = (params) => http.get(`/admin/education/student-guardians?${qs(params)}`)
export const createStudentGuardian = (payload) => http.post('/admin/education/student-guardians', payload)
export const verifyStudentGuardian = (id, payload) => http.post(`/admin/education/student-guardians/${id}/verification`, payload)
export const restrictStudentGuardian = (id, payload) => http.post(`/admin/education/student-guardians/${id}/restriction`, payload)
export const consentStudentGuardian = (id, payload) => http.post(`/admin/education/student-guardians/${id}/consent`, payload)
export const updateStudentGuardian = (id, payload) => http.put(`/admin/education/student-guardians/${id}`, payload)
export const deleteStudentGuardian = (id) => http.delete(`/admin/education/student-guardians/${id}`)
export const listTeachingAssignments = (params) => http.get(`/admin/education/teaching-assignments?${qs(params)}`)
export const createTeachingAssignment = (payload) => http.post('/admin/education/teaching-assignments', payload)
export const updateTeachingAssignment = (id, payload) => http.put(`/admin/education/teaching-assignments/${id}`, payload)
export const deleteTeachingAssignment = (id) => http.delete(`/admin/education/teaching-assignments/${id}`)

// 教育行业：AI 知识库
export const listKnowledgeBases = (params) => http.get(`/admin/knowledge-bases?${qs(params)}`)
export const createKnowledgeBase = (payload) => http.post('/admin/knowledge-bases', payload)
export const updateKnowledgeBase = (id, payload) => http.put(`/admin/knowledge-bases/${id}`, payload)
export const deleteKnowledgeBase = (id) => http.delete(`/admin/knowledge-bases/${id}`)
export const listKnowledgeDocuments = (knowledgeBaseId, params) => http.get(`/admin/knowledge-documents?${qs({ knowledgeBaseId, ...params })}`)
export const createKnowledgeTextDocument = (payload) => http.post('/admin/knowledge-documents/text', payload)
export const importKnowledgeDocument = (knowledgeBaseId, title, file) => {
  const data = new FormData()
  data.append('file', file)
  return http.upload(`/admin/knowledge-documents/import?${qs({ knowledgeBaseId, title })}`, data)
}
export const deleteKnowledgeDocument = (id) => http.delete(`/admin/knowledge-documents/${id}`)
export const rebuildKnowledgeDocument = (id) => http.post(`/admin/knowledge-documents/${id}/rebuild`)
export const rebuildKnowledgeBaseIndex = (id) => http.post(`/admin/knowledge-bases/${id}/rebuild-index`)
export const getKnowledgeIndexConsistency = (id) => http.get(`/admin/knowledge-bases/${id}/index-consistency`)
export const listKnowledgeIndexTasks = (params) => http.get(`/admin/knowledge-index-tasks?${qs(params)}`)
export const retryKnowledgeIndexTask = (id) => http.post(`/admin/knowledge-index-tasks/${id}/retry`)
export const searchKnowledge = (knowledgeBaseId, keyword, limit = 20) => http.get(`/admin/knowledge-search?${qs({ knowledgeBaseId, keyword, limit })}`)
export const askEducationAssistant = (payload) => http.post('/education/ai/assistant/ask', payload)
export const getAiModelStatus = () => http.get('/ai/model/status')
export const getSchedulePolicy = (semesterCode) => http.get(`/admin/education/schedule-policy?${qs({ semesterCode })}`)
export const saveSchedulePolicy = (payload) => http.put('/admin/education/schedule-policy', payload)
export const submitScheduleGenerationJob = (payload) => http.post('/admin/education/schedule-generation-jobs', payload)
export const listScheduleGenerationJobs = (semesterCode) => http.get(`/admin/education/schedule-generation-jobs?${qs({ semesterCode })}`)
export const cancelScheduleGenerationJob = (id) => http.post(`/admin/education/schedule-generation-jobs/${id}/cancel`)
export const updateScheduleCandidateGovernance = (id, payload) => http.put(`/admin/education/schedule-candidates/${id}/governance`, payload)
export const submitScheduleCandidateReview = (id) => http.post(`/admin/education/schedule-candidates/${id}/submit-review`)
export const reviewScheduleCandidate = (id, approved, comment) => http.post(`/admin/education/schedule-candidates/${id}/review?${qs({ approved, comment })}`)
export const listSchedulingAgentProposals = (semesterCode, params) => http.get(`/education/agents/scheduling/proposals?${qs({ semesterCode, ...params })}`)
export const createSchedulingAgentProposal = (payload) => http.post('/education/agents/scheduling/proposals', payload)
export const confirmSchedulingAgentProposal = (id) => http.post(`/education/agents/scheduling/proposals/${id}/confirm`)
export const applySchedulingAgentProposal = (id) => http.post(`/education/agents/scheduling/proposals/${id}/apply`)
export const rejectSchedulingAgentProposal = (id) => http.post(`/education/agents/scheduling/proposals/${id}/reject`)
export const analyzeAcademicSchedule = (semesterCode) => http.get(`/education/agents/academic/analyze?${qs({ semesterCode })}`)

/**
 * @typedef {Object} AiSchedulingRunCreatePayload
 * @property {string} clientRequestId 客户端幂等请求标识
 * @property {string} semesterCode 学期编码
 * @property {string} requestText 自然语言排课需求
 * @property {'GLOBAL'|'LOCAL'} mode 排课范围
 * @property {string[]} [selectedOfferingIds] LOCAL 模式选中的教学任务
 * @property {number} [candidateCount] 请求生成的候选数量
 */

/**
 * @param {AiSchedulingRunCreatePayload} payload
 */
export const createAiSchedulingRun = (payload) => http.post('/admin/education/scheduling/ai/runs', payload)

/**
 * @param {string} id
 */
export const getAiSchedulingRun = (id) => http.get(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}`)
export const getAiSchedulingRuleCatalog = () => http.get('/admin/education/scheduling/ai/rule-catalog')
export const getAiSchedulingRuleEvidence = (id, candidateId) => http.get(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/candidates/${encodeURIComponent(candidateId)}/rule-evidence`)
export const getAiSchedulingDateImpact = (id) => http.get(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/date-impact`)

/**
 * @param {string} id
 * @param {{ answer: string, expectedPlanVersion: number }} payload
 */
export const replyAiSchedulingRun = (id, payload) => http.post(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/reply`, payload)

/**
 * @param {string} id
 * @param {{ expectedPlanVersion: number }} payload
 */
export const confirmAiSchedulingRun = (id, payload) => http.post(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/confirm`, payload)

/**
 * @param {string} id
 */
export const generateAiSchedulingRun = (id) => http.post(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/generate`)

/**
 * @param {string} id
 */
export const listAiSchedulingCandidates = (id) => http.get(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/candidates`)

export const compareAiSchedulingCandidates = (id, candidateIds) => http.post(
  `/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/compare`, candidateIds,
)

export const previewAiSchedulingCandidate = (id, candidateId) => http.get(
  `/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/candidates/${encodeURIComponent(candidateId)}/preview`,
)

export const explainAiSchedulingCandidate = (id, candidateId) => http.get(
  `/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/candidates/${encodeURIComponent(candidateId)}/explanation`,
)

/**
 * @param {string} id
 */
export const cancelAiSchedulingRun = (id) => http.post(`/admin/education/scheduling/ai/runs/${encodeURIComponent(id)}/cancel`)

export const listTeachingClassMembers = (offeringId, params = {}) => http.get(`/admin/education/teaching-class-members?${qs({ ...params, offeringId })}`)
export const enrollTeachingClassStudent = (offeringId, studentId) =>
  http.post(`/admin/education/course-offerings/${offeringId}/enroll`, {
    studentId
  })
export const withdrawTeachingClassStudent = (offeringId, studentId) =>
  http.post(`/admin/education/course-offerings/${offeringId}/withdraw`, {
    studentId
  })

// Workflow Node Templates
export const listWorkflowNodeTemplates = (params) => http.get(`/admin/workflow-node-templates/list?${qs(params)}`)
export const createWorkflowNodeTemplate = (payload) => http.post('/admin/workflow-node-templates', payload)
export const updateWorkflowNodeTemplate = (payload) => http.put('/admin/workflow-node-templates', payload)
export const deleteWorkflowNodeTemplate = (id) => http.delete(`/admin/workflow-node-templates/${id}`)

export const listWorkflowEdges = (params) => http.get(`/admin/workflow-edges/list?${qs(params)}`)
export const createWorkflowEdge = (payload) => http.post('/admin/workflow-edges', payload)
export const updateWorkflowEdge = (payload) => http.put('/admin/workflow-edges', payload)
export const deleteWorkflowEdge = (id) => http.delete(`/admin/workflow-edges/${id}`)

// Agent Specs
export const listAgentSpecs = (params) => http.get(`/agent/specs/list?${qs(params)}`)
export const agentSpecDetail = (id) => http.get(`/agent/specs/${id}`)
export const agentSpecByCode = (agentCode) => http.get(`/agent/specs/by-code?${qs({ agentCode })}`)
export const createAgentSpec = (payload) => http.post('/agent/specs', payload)
export const updateAgentSpec = (payload) => http.put('/agent/specs', payload)
export const deleteAgentSpec = (id) => http.delete(`/agent/specs/${id}`)
export const refreshAgentSpecs = () => http.post('/agent/specs/refresh')
export const runWorkflowNode = (payload) => http.post('/workflow-node/run', payload)
export const getAgentTrace = (params) => http.get(`/agent/trace?${qs(params)}`)
export const getAgentTraceAssembled = (params) => http.get(`/agent/trace/assembled?${qs(params)}`)

// Workflow Draft
export const saveWorkflowDraft = (payload) => http.post('/workflow-draft/save', payload)
export const getLatestWorkflowDraft = (params) => http.get(`/workflow-draft/latest?${qs(params)}`)
export const publishWorkflowDraft = (payload) => http.post('/workflow-draft/publish', payload)

// Project Assets
export const listProjectRoleAssets = (params) => http.get(`/assets/roles/list?${qs(params)}`)
export const listProjectSceneAssets = (params) => http.get(`/assets/scenes/list?${qs(params)}`)
export const listProjectPropAssets = (params) => http.get(`/assets/props/list?${qs(params)}`)
export const listProjectRelationshipAssets = (params) => http.get(`/assets/relationships/list?${qs(params)}`)

// Skills
export const listSkills = (params) => http.get(`/skill/defs/list?${qs(params)}`)
export const createSkill = (payload) => http.post('/skill/defs', payload)
export const updateSkill = (payload) => http.put('/skill/defs', payload)
export const deleteSkill = (id) => http.delete(`/skill/defs/${id}`)

// Tools
export const listTools = (params) => http.get(`/tool/defs/list?${qs(params)}`)
export const createTool = (payload) => http.post('/tool/defs', payload)
export const updateTool = (payload) => http.put('/tool/defs', payload)
export const deleteTool = (id) => http.delete(`/tool/defs/${id}`)

// Task Logs (执行监控)
export const listTaskLogs = (params) => http.get(`/ai-model/task-logs/list?${qs(params)}`)
export const taskLogDetail = (id) => http.get(`/ai-model/task-logs/${id}`)
export const deleteTaskLog = (id) => http.delete(`/ai-model/task-logs/${id}`)

// Storyboard Prompt Template Profiles
export const listPromptTemplateProfiles = (params) => http.get(`/prompt-template/profiles/list?${qs(params)}`)
export const getPromptTemplateProfile = (id) => http.get(`/prompt-template/profiles/${id}`)
export const createPromptTemplateProfile = (payload) => http.post('/prompt-template/profiles', payload)
export const updatePromptTemplateProfile = (payload) => http.put('/prompt-template/profiles', payload)
export const deletePromptTemplateProfile = (id) => http.delete(`/prompt-template/profiles/${id}`)
