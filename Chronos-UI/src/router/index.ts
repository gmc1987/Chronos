import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '../app/layout/AdminLayout.vue'
import { getAdminRoles, getDeliveryContext, hasAdminPermission, isAdminAuthed, mustChangeAdminPassword } from '../store/auth'
import PortalLayout from '../app/layout/PortalLayout.vue'
import { industryContext, packagedIndustryRoutes } from '../industries/core'

// 页面按路由拆包，避免登录页一次下载整个管理后台和行业模块。
const AdminLogin = () => import('../app/pages/AdminLogin.vue')
const AdminOverview = () => import('../app/pages/AdminOverview.vue')
const AdminUsers = () => import('../modules/iam/pages/AdminUsers.vue')
const AdminMenus = () => import('../modules/iam/pages/AdminMenus.vue')
const AdminRoles = () => import('../modules/iam/pages/AdminRoles.vue')
const AdminPermissions = () => import('../modules/iam/pages/AdminPermissions.vue')
const AdminPermissionDefinitions = () => import('../modules/iam/pages/AdminPermissionDefinitions.vue')
const AdminOrganizations = () => import('../modules/iam/pages/AdminOrganizations.vue')
const AdminDirectory = () => import('../modules/iam/pages/AdminDirectory.vue')
const AdminCustomers = () => import('../modules/iam/pages/AdminCustomers.vue')
const AdminDicts = () => import('../modules/iam/pages/AdminDicts.vue')
const AdminAuditLogs = () => import('../modules/iam/pages/AdminAuditLogs.vue')
const AdminAiModels = () => import('../modules/ai/pages/AdminAiModels.vue')
const AdminAiApis = () => import('../modules/ai/pages/AdminAiApis.vue')
const AdminAgents = () => import('../modules/ai/pages/AdminAgents.vue')
const AdminSkills = () => import('../modules/ai/pages/AdminSkills.vue')
const AdminTools = () => import('../modules/ai/pages/AdminTools.vue')
const AdminAgentLogs = () => import('../modules/ai/pages/AdminAgentLogs.vue')
const AdminStoryboardPromptProfiles = () => import('../modules/ai/pages/AdminStoryboardPromptProfiles.vue')
const AdminWorkflows = () => import('../modules/workflow/pages/AdminWorkflows.vue')
const AdminWorkflowNodes = () => import('../modules/workflow/pages/AdminWorkflowNodes.vue')
const AdminForms = () => import('../modules/workflow/pages/AdminForms.vue')
const AdminWorkflowOutbox = () => import('../modules/workflow/pages/AdminWorkflowOutbox.vue')
const AdminWorkflowIncidents = () => import('../modules/workflow/pages/AdminWorkflowIncidents.vue')
const AdminIntegrationCenter = () => import('../modules/integration/pages/AdminIntegrationCenter.vue')
const TeacherPersonnelWorkbench = () => import('../modules/education/pages/TeacherPersonnelWorkbench.vue')
const PortalWorkflowStart = () => import('../modules/workflow/pages/PortalWorkflowStart.vue')
const PortalWorkflowForms = () => import('../modules/workflow/pages/PortalWorkflowForms.vue')
const PortalWorkflowTasks = () => import('../modules/workflow/pages/PortalWorkflowTasks.vue')
const PortalWorkflowDelegations = () => import('../modules/workflow/pages/PortalWorkflowDelegations.vue')
const PortalWorkflowNotifications = () => import('../modules/workflow/pages/PortalWorkflowNotifications.vue')
const ChangePassword = () => import('../app/pages/ChangePassword.vue')
const PortalLogin = () => import('../app/pages/PortalLogin.vue')
const PortalHome = () => import('../modules/portal/pages/PortalHome.vue')
const PortalApplications = () => import('../modules/portal/pages/PortalApplications.vue')
const PortalEducationSchedule = () => import('../modules/education/pages/PortalEducationSchedule.vue')
const PortalHeadTeacherWorkbench = () => import('../modules/education/pages/PortalHeadTeacherWorkbench.vue')
const PortalClassNotices = () => import('../modules/education/pages/PortalClassNotices.vue')
const PortalLeaves = () => import('../modules/education/pages/PortalLeaves.vue')
const PortalBusinessTrips = () => import('../modules/collaboration/pages/PortalBusinessTrips.vue')
const CollaborationOffice = () => import('../modules/collaboration/pages/CollaborationOffice.vue')
const OfficialDocuments = () => import('../modules/collaboration/pages/OfficialDocuments.vue')
const SharedFiles = () => import('../modules/collaboration/pages/SharedFiles.vue')
const PortalClassroomReservations = () => import('../modules/education/pages/PortalClassroomReservations.vue')
const AdminLeaveManagement = () => import('../modules/education/pages/AdminLeaveManagement.vue')
const PortalExamInvigilation = () => import('../modules/education/pages/PortalExamInvigilation.vue')
const PortalMyExams = () => import('../modules/education/pages/PortalMyExams.vue')
const PortalMeetings = () => import('../modules/education/pages/PortalMeetings.vue')
const PortalGrades = () => import('../modules/education/pages/PortalGrades.vue')
const PortalFamily = () => import('../modules/education/pages/PortalFamily.vue')
const PortalParentFeedback = () => import('../modules/education/pages/PortalParentFeedback.vue')
const PortalCommunicationRecords = () => import('../modules/education/pages/PortalCommunicationRecords.vue')
const PortalParentMeetings = () => import('../modules/education/pages/PortalParentMeetings.vue')
const AdminHomeSchool = () => import('../modules/education/pages/AdminHomeSchool.vue')
const AdminParents = () => import('../modules/education/pages/AdminParents.vue')
const AdminParentMeetings = () => import('../modules/education/pages/AdminParentMeetings.vue')
const AdminMiniProgramEntry = () => import('../modules/education/pages/AdminMiniProgramEntry.vue')
const AdminClassGroups = () => import('../modules/education/pages/AdminClassGroups.vue')
const AdminParentFeedback = () => import('../modules/education/pages/AdminParentFeedback.vue')
const AdminCommunicationRecords = () => import('../modules/education/pages/AdminCommunicationRecords.vue')
const AdminSupervision = () => import('../modules/education/pages/AdminSupervision.vue')
const AdminDataCenter = () => getDeliveryContext().mode === 'customer'
  ? import('../modules/education/pages/SchoolAnalytics.vue')
  : import('../modules/education/pages/AdminDataCenter.vue')
const PortalSupervision = () => import('../modules/education/pages/PortalSupervision.vue')
const PortalSupervisionTeaching = () => import('../modules/education/pages/PortalSupervisionTeaching.vue')
const AdminTeachingPlan = () => import('../modules/education/pages/AdminTeachingPlan.vue')
const AdminLessonPlans = () => import('../modules/education/pages/AdminLessonPlans.vue')
const AdminPreparation = () => import('../modules/education/pages/AdminPreparation.vue')
const PortalTeachingCenter = () => import('../modules/education/pages/PortalTeachingCenter.vue')
const AdminCourseware = () => import('../modules/education/pages/AdminCourseware.vue')
const AdminMaterials = () => import('../modules/education/pages/AdminMaterials.vue')
const AdminScoreCenter = () => import('../modules/education/pages/AdminScoreCenter.vue')
const AdminAccommodation = () => import('../modules/education/pages/AdminAccommodation.vue')
const AdminScoreClassAnalysis = () => import('../modules/education/pages/AdminScoreClassAnalysis.vue')
const AdminScoreGradeAnalysis = () => import('../modules/education/pages/AdminScoreGradeAnalysis.vue')
const AdminScoreSubjectAnalysis = () => import('../modules/education/pages/AdminScoreSubjectAnalysis.vue')
const AdminScoreTrendAnalysis = () => import('../modules/education/pages/AdminScoreTrendAnalysis.vue')
const AdminScoreKnowledgeAnalysis = () => import('../modules/education/pages/AdminScoreKnowledgeAnalysis.vue')
const TeachingResourceWorkbench = () => import('../modules/education/pages/TeachingResourceWorkbench.vue')
const AdminHomework = () => import('../modules/education/pages/AdminHomework.vue')
const AdminHomeworkAnalysis = () => import('../modules/education/pages/AdminHomeworkAnalysis.vue')
const PortalHomework = () => import('../modules/education/pages/PortalHomework.vue')
const AdminQuestionBank = () => import('../modules/education/pages/AdminQuestionBank.vue')
const AdminKnowledgePoints = () => import('../modules/education/pages/AdminKnowledgePoints.vue')
const AdminMistakes = () => import('../modules/education/pages/AdminMistakes.vue')
const AdminResearch = () => import('../modules/education/pages/AdminResearch.vue')
const ResearchWorkbench = () => import('../modules/education/pages/ResearchWorkbench.vue')
const ErrorBook = () => import('../modules/education/pages/ErrorBook.vue')
const AdminPortal = () => import('../modules/portal/pages/AdminPortal.vue')
const AdminPublications = () => import('../modules/message/pages/AdminPublications.vue')
const AdminNotificationSettings = () => import('../modules/message/pages/AdminNotificationSettings.vue')
const AdminIntegrations = () => import('../modules/integration/pages/AdminIntegrations.vue')
const AdminRecurringMeetings = () => import('../modules/education/pages/AdminRecurringMeetings.vue')
const PortalPublications = () => import('../modules/message/pages/PortalPublications.vue')
const PortalPublicationDetail = () => import('../modules/message/pages/PortalPublicationDetail.vue')
const AdminRepairOrders = () => import('../modules/facility/pages/AdminRepairOrders.vue')
const AdminTechnicians = () => import('../modules/facility/pages/AdminTechnicians.vue')
const AdminMaintenanceMaterials = () => import('../modules/facility/pages/AdminMaintenanceMaterials.vue')
const AdminMaterialRequests = () => import('../modules/facility/pages/AdminMaterialRequests.vue')
const AdminMaintenanceLedger = () => import('../modules/facility/pages/AdminMaintenanceLedger.vue')
const PortalAssetWork = () => import('../modules/facility/pages/PortalAssetWork.vue')
const AdminAssetMaintenance = () => import('../modules/facility/pages/AdminAssetMaintenance.vue')
const PortalAssetStocktakes = () => import('../modules/facility/pages/PortalAssetStocktakes.vue')
const PortalAssetIntake = () => import('../modules/facility/pages/PortalAssetIntake.vue')
const AdminAssetStocktakeDifferences = () => import('../modules/facility/pages/AdminAssetStocktakeDifferences.vue')
const AdminAssetStatistics = () => import('../modules/facility/pages/AdminAssetStatistics.vue')
const AdminAssetStocktakes = () => import('../modules/facility/pages/AdminAssetStocktakes.vue')
const AdminAssetRequests = () => import('../modules/facility/pages/AdminAssetRequests.vue')
const AdminAssetOperations = () => import('../modules/facility/pages/AdminAssetOperations.vue')
const AdminFacilityAssets = () => import('../modules/facility/pages/AdminFacilityAssets.vue')
const PortalRepairOrders = () => import('../modules/facility/pages/PortalRepairOrders.vue')

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/portal' },
    { path: '/admission-checkin', name: 'public-admission-checkin', component: () => import('../modules/education/pages/PublicAdmissionCheckin.vue') },
    { path: '/login', name: 'portal-login', component: PortalLogin },
    { path: '/catering', name: 'catering-workspace', component: () => import('../industries/catering/CateringWorkspace.vue') },
    {
      path: '/portal',
      component: PortalLayout,
      children: [
        { path: '', name: 'portal-home', component: PortalHome },
        { path: 'apps', name: 'portal-apps', component: PortalApplications },
        { path: 'education/schedule', name: 'portal-education-schedule', component: PortalEducationSchedule },
        { path: 'education/head-teacher', name: 'portal-education-head-teacher', component: PortalHeadTeacherWorkbench },
        { path: 'education/class-notices', name: 'portal-education-class-notices', component: PortalClassNotices },
        { path: 'education/leaves', name: 'portal-education-leaves', component: PortalLeaves },
        { path: 'collaboration/business-trips', name: 'portal-business-trips', component: PortalBusinessTrips },
        { path: 'collaboration', name: 'portal-collaboration', component: CollaborationOffice },
        { path: 'collaboration/documents', name: 'portal-official-documents', component: OfficialDocuments },
        { path: 'collaboration/files', name: 'portal-shared-files', component: SharedFiles },
        { path: 'education/classroom-reservations', name: 'portal-education-classroom-reservations', component: PortalClassroomReservations },
        { path: 'education/exam/invigilation', name: 'portal-education-exam-invigilation', component: PortalExamInvigilation },
        { path: 'education/exam/my-exams', name: 'portal-education-my-exams', component: PortalMyExams },
        { path: 'education/meetings', name: 'portal-education-meetings', component: PortalMeetings },
        { path: 'education/grades', name: 'portal-education-grades', component: PortalGrades },
        { path: 'education/family', name: 'portal-education-family', component: PortalFamily },
        { path: 'education/family/feedback', name: 'portal-education-family-feedback', component: PortalParentFeedback },
        { path: 'education/family/communications', name: 'portal-education-family-communications', component: PortalCommunicationRecords },
        { path: 'education/family/meetings', name: 'portal-education-family-meetings', component: PortalParentMeetings },
        { path: 'education/supervision', name: 'portal-education-supervision', component: PortalSupervision },
        { path: 'education/supervision/teaching', name: 'portal-education-supervision-teaching', component: PortalSupervisionTeaching },
        { path: 'education/homework', name: 'portal-education-homework', component: PortalHomework },
        { path: 'education/teaching-center', name: 'portal-education-teaching-center', component: PortalTeachingCenter },
        { path: 'education/teaching/plans', name: 'portal-education-teaching-plans', component: AdminTeachingPlan },
        { path: 'education/teaching/lessons', name: 'portal-education-teaching-lessons', component: AdminLessonPlans },
        { path: 'education/teaching/preparations', name: 'portal-education-teaching-preparations', component: AdminPreparation },
        { path: 'education/teaching/courseware', name: 'portal-education-teaching-courseware', component: AdminCourseware },
        { path: 'education/teaching/materials', name: 'portal-education-teaching-materials', component: AdminMaterials },
        { path: 'education/teaching/questions', name: 'portal-education-teaching-questions', component: AdminQuestionBank },
        { path: 'education/teaching/knowledge-points', name: 'portal-education-teaching-knowledge-points', component: AdminKnowledgePoints },
        { path: 'education/teaching/research', name: 'portal-education-teaching-research', component: AdminResearch },
        { path: 'education/teaching/mistakes', name: 'portal-education-teaching-mistakes', component: AdminMistakes },
        { path: 'tasks', name: 'portal-tasks', component: PortalWorkflowTasks },
        { path: 'workflow-delegations', name: 'portal-workflow-delegations', component: PortalWorkflowDelegations },
        { path: 'workflow-notifications', name: 'portal-workflow-notifications', component: PortalWorkflowNotifications },
        { path: 'education/teacher-personnel', name: 'portal-teacher-personnel', component: TeacherPersonnelWorkbench, props: { portal: true } },
        { path: 'workflows', name: 'portal-workflows', component: PortalWorkflowStart },
        { path: 'workflow-instances/:id/forms', name: 'portal-workflow-forms', component: PortalWorkflowForms },
        { path: 'publications', name: 'portal-publications', component: PortalPublications },
        { path: 'publications/:id', name: 'portal-publication-detail', component: PortalPublicationDetail },
        { path: 'facility/repairs', name: 'portal-facility-repairs', component: PortalRepairOrders },
        { path: 'facility/asset-work', name: 'portal-asset-work', component: PortalAssetWork },
        { path: 'facility/asset-stocktakes', name: 'portal-facility-asset-stocktakes', component: PortalAssetStocktakes },
        { path: 'facility/asset-intake', name: 'portal-facility-asset-intake', component: PortalAssetIntake },
      ],
    },
    { path: '/admin/login', name: 'admin-login', component: AdminLogin },
    { path: '/account/change-password', name: 'change-password', component: ChangePassword },
    {
      path: '/admin',
      component: AdminLayout,
      children: [
        { path: '', redirect: '/admin/overview' },
        { path: 'overview', name: 'admin-overview', component: AdminOverview },
        { path: 'sales-delivery', name: 'admin-sales-delivery', component: () => import('../modules/delivery/pages/AdminSalesDelivery.vue') },
        { path: 'delivery-access', name: 'admin-delivery-access', component: () => import('../modules/delivery/pages/AdminDeliveryAccess.vue') },
        { path: 'users', name: 'admin-users', component: AdminUsers },
        { path: 'menus', name: 'admin-menus', component: AdminMenus },
        { path: 'roles', name: 'admin-roles', component: AdminRoles },
        { path: 'permissions', name: 'admin-permissions', component: AdminPermissions },
        { path: 'permission-definitions', name: 'admin-permission-definitions', component: AdminPermissionDefinitions },
        { path: 'organizations', name: 'admin-organizations', component: AdminOrganizations,
          meta: { requiredPermissions: ['iam:organization:view', 'iam:organization:manage', 'iam:role:authorize'] } },
        { path: 'directory', name: 'admin-directory', component: AdminDirectory },
        { path: 'customers', name: 'admin-customers', component: AdminCustomers },
        { path: 'dicts', name: 'admin-dicts', component: AdminDicts },
        { path: 'audit-logs', name: 'admin-audit-logs', component: AdminAuditLogs },
        { path: 'portal', name: 'admin-portal', component: AdminPortal },
        { path: 'ai-models', name: 'admin-ai-models', component: AdminAiModels },
        { path: 'ai-model/models', redirect: { name: 'admin-ai-models' } },
        { path: 'ai-model/apis', name: 'admin-ai-apis', component: AdminAiApis },
        { path: 'agent/agents', name: 'admin-agents', component: AdminAgents },
        { path: 'agent/skills', name: 'admin-skills', component: AdminSkills },
        { path: 'agent/tools', name: 'admin-tools', component: AdminTools },
        { path: 'workflow/workflow-nodes', name: 'admin-workflow-nodes', component: AdminWorkflowNodes },
        { path: 'workflow/forms', name: 'admin-forms', component: AdminForms },
        { path: 'agent/agent-logs', name: 'admin-agent-logs', component: AdminAgentLogs },
        { path: 'storyboard/prompt', name: 'admin-storyboard-prompt', component: AdminStoryboardPromptProfiles },
        { path: 'workflows', name: 'admin-workflows', component: AdminWorkflows },
        { path: 'workflow/outbox', name: 'admin-workflow-outbox', component: AdminWorkflowOutbox },
        { path: 'workflow/incidents', name: 'admin-workflow-incidents', component: AdminWorkflowIncidents },
        { path: 'integration', name: 'admin-integration-center', component: AdminIntegrationCenter },
        { path: 'publications', name: 'admin-publications', component: AdminPublications },
        { path: 'message-settings', name: 'admin-message-settings', component: AdminNotificationSettings },
        { path: 'integrations', name: 'admin-integrations', component: AdminIntegrations },
        { path: 'facility', redirect: { name: 'admin-facility-repairs' } },
        { path: 'facility/repairs', name: 'admin-facility-repairs', component: AdminRepairOrders,
          meta: { requiredPermissions: ['facility:repair:view', 'facility:repair:manage'] } },
        { path: 'facility/technicians', name: 'admin-facility-technicians', component: AdminTechnicians,
          meta: { requiredPermissions: ['facility:technician:view', 'facility:technician:manage'] } },
        { path: 'facility/materials', name: 'admin-facility-materials', component: AdminMaintenanceMaterials,
          meta: { requiredPermissions: ['facility:material:view', 'facility:material:manage'] } },
        { path: 'facility/material-requests', name: 'admin-facility-material-requests', component: AdminMaterialRequests,
          meta: { requiredPermissions: ['facility:material-request:view', 'facility:material-request:manage'] } },
        { path: 'facility/ledger', name: 'admin-facility-ledger', component: AdminMaintenanceLedger,
          meta: { requiredPermissions: ['facility:ledger:view', 'facility:repair:manage'] } },
        { path: 'facility/assets', redirect: { name: 'admin-facility-assets' } },
        { path: 'assets', redirect: { name: 'admin-facility-assets' } },
        { path: 'assets/registry', name: 'admin-facility-assets', component: AdminFacilityAssets,
          meta: { requiredPermissions: ['facility:asset:view'] } },
        { path: 'assets/requests', name: 'admin-asset-requests', component: AdminAssetRequests,
          meta: { requiredPermissions: ['facility:asset:view', 'facility:asset:manage', 'facility:asset-lifecycle:review'] } },
        { path: 'assets/stocktakes', name: 'admin-asset-stocktakes', component: AdminAssetStocktakes,
          meta: { requiredPermissions: ['facility:asset:view', 'facility:asset:manage', 'facility:asset-lifecycle:review'] } },
        { path: 'assets/stocktake-differences', name: 'admin-asset-stocktake-differences', component: AdminAssetStocktakeDifferences,
          meta: { requiredPermissions: ['facility:asset:view', 'facility:asset:manage', 'facility:asset-lifecycle:review'] } },
        { path: 'assets/statistics', name: 'admin-asset-statistics', component: AdminAssetStatistics,
          meta: { requiredPermissions: ['facility:asset:view', 'facility:asset:manage', 'facility:asset-lifecycle:review'] } },
        { path: 'assets/maintenance', name: 'admin-asset-maintenance', component: AdminAssetMaintenance,
          meta: { requiredPermissions: ['facility:asset:view'] } },
        { path: 'assets/inventory', name: 'admin-asset-inventory', component: AdminAssetOperations, props: { kind: 'inventory' },
          meta: { requiredPermissions: ['facility:material:view', 'facility:material:manage'] } },
        { path: 'assets/incidents', name: 'admin-asset-incidents', component: AdminAssetOperations, props: { kind: 'incidents' },
          meta: { requiredPermissions: ['facility:asset:view'] } },
        { path: 'education/meeting/recurring', name: 'admin-education-recurring-meetings', component: AdminRecurringMeetings },
        { path: 'education/teaching-center/plan', name: 'admin-education-teaching-plan', component: AdminTeachingPlan },
        { path: 'education/teaching-center/lesson-plan', name: 'admin-education-lesson-plan', component: AdminLessonPlans },
        { path: 'teaching/plans', name: 'teaching-plans', component: AdminTeachingPlan },
        { path: 'teaching/lessons', name: 'teaching-lessons', component: AdminLessonPlans },
        { path: 'education/teaching-center/preparation', name: 'admin-education-preparation', component: AdminPreparation },
        { path: 'education/preparation', redirect: { name: 'admin-education-preparation' } },
        { path: 'education/teaching-center/courseware', name: 'admin-education-courseware', component: AdminCourseware },
        { path: 'education/courseware', redirect: { name: 'admin-education-courseware' } },
        { path: 'education/teaching-center/material', name: 'admin-education-material', component: AdminMaterials },
        { path: 'education/teaching-center/materials', redirect: { name: 'admin-education-material' } },
        { path: 'education/score-center', name: 'admin-education-score-center', component: AdminScoreCenter },
        { path: 'education/accommodations', name: 'admin-education-accommodations', component: AdminAccommodation,
          meta: { requiredPermissions: ['education:accommodation:view', 'education:accommodation:manage'] } },
        { path: 'education/score-center/class-analysis', name: 'admin-education-score-class-analysis', component: AdminScoreClassAnalysis },
        { path: 'education/score-center/grade-analysis', name: 'admin-education-score-grade-analysis', component: AdminScoreGradeAnalysis },
        { path: 'education/score-center/subject-analysis', name: 'admin-education-score-subject-analysis', component: AdminScoreSubjectAnalysis },
        { path: 'education/score-center/trend-analysis', name: 'admin-education-score-trend-analysis', component: AdminScoreTrendAnalysis },
        { path: 'education/score-center/knowledge-analysis', name: 'admin-education-score-knowledge-analysis', component: AdminScoreKnowledgeAnalysis },
        { path: 'education/leaves', name: 'admin-education-leaves', component: AdminLeaveManagement },
        { path: 'education/home-school', redirect: { name: 'admin-education-home-school-notices' } },
        { path: 'education/parents', name: 'admin-education-parents', component: AdminParents },
        { path: 'education/home-school/notices', name: 'admin-education-home-school-notices', component: AdminHomeSchool },
        { path: 'education/parent-meetings', name: 'admin-education-parent-meetings', component: AdminParentMeetings },
        { path: 'education/mini-program', name: 'admin-education-mini-program', component: AdminMiniProgramEntry,
          meta: { requiredPermissions: ['education:mini-program:entry:manage'] } },
        { path: 'education/home-school/class-groups', name: 'admin-education-class-groups', component: AdminClassGroups },
        { path: 'education/home-school/feedback', name: 'admin-education-home-school-feedback', component: AdminParentFeedback },
        { path: 'education/home-school/communications', name: 'admin-education-home-school-communications', component: AdminCommunicationRecords },
        { path: 'education/supervision', name: 'admin-education-supervision', component: AdminSupervision },
        { path: 'education/data-center', name: 'admin-education-data-center', component: AdminDataCenter },
        { path: 'education/materials', redirect: { name: 'admin-education-material' } },
        { path: 'teaching/resources', name: 'teaching-resources', component: TeachingResourceWorkbench },
        { path: 'education/teaching-center/homework', name: 'admin-education-homework', component: AdminHomework,
          meta: { requiredPermissions: ['education:homework:manage', 'education:homework:create', 'education:homework:update', 'education:homework:publish'] } },
        { path: 'education/teaching-center/homework-analysis', name: 'admin-education-homework-analysis', component: AdminHomeworkAnalysis,
          meta: { requiredPermissions: ['education:homework:manage', 'education:homework:analysis:view'] } },
        { path: 'education/teaching-center/question-bank', name: 'admin-education-question-bank', component: AdminQuestionBank },
        { path: 'education/question-bank', redirect: { name: 'admin-education-question-bank' } },
        { path: 'teaching/question-banks', name: 'teaching-question-banks', component: AdminQuestionBank },
        { path: 'education/teaching-center/knowledge-point', name: 'admin-education-knowledge-point', component: AdminKnowledgePoints },
        { path: 'education/teaching-center/knowledge-points', redirect: { name: 'admin-education-knowledge-point' } },
        { path: 'education/knowledge-points', redirect: { name: 'admin-education-knowledge-point' } },
        { path: 'teaching/knowledge-points', name: 'teaching-knowledge-points', component: AdminKnowledgePoints },
        { path: 'teaching/research', name: 'teaching-research', component: ResearchWorkbench },
        { path: 'teaching/error-book', name: 'teaching-error-book', component: ErrorBook },
        { path: 'education/teaching-center/error-book', name: 'admin-education-error-book', component: AdminMistakes },
        { path: 'education/teaching-center/mistakes', redirect: { name: 'admin-education-error-book' } },
        { path: 'education/teaching-center/research', name: 'admin-education-research', component: AdminResearch },
        { path: 'education/research', redirect: { name: 'admin-education-research' } },
        ...packagedIndustryRoutes(),
      ],
    },
  ],
})

router.beforeEach((to) => {
  if (to.path === '/account/change-password' && !isAdminAuthed()) return '/login'
  if (isAdminAuthed() && mustChangeAdminPassword() && to.path !== '/account/change-password') return '/account/change-password'
  if (to.name === 'catering-workspace') {
    if (industryContext.code !== 'CATERING') return '/portal'
    return isAdminAuthed() ? true : '/login'
  }
  if (industryContext.code === 'CATERING' && (to.path.startsWith('/portal')
      || (to.path === '/admin/login' && isAdminAuthed())
      || (to.path.startsWith('/admin/') && to.path !== '/admin/login' && isAdminAuthed()
        && !getAdminRoles().some((role: { roleCode: string }) => role.roleCode === 'SUPER_ADMIN')))) {
    return isAdminAuthed() ? '/catering' : '/login'
  }
  if (isAdminAuthed()) {
    const delivery = getDeliveryContext()
    if (delivery.mode === 'customer' && to.name === 'admin-ai-models'
        && !getAdminRoles().some((role: { roleCode: string }) =>
          ['SUPER_ADMIN', 'DELIVERY_GROUP_ADMIN'].includes(role.roleCode))) {
      return '/admin/delivery-access'
    }
    const licensedPublicationDetail = to.name === 'portal-publication-detail'
      && delivery.routes?.includes('/portal/publications')
    const licensedWorkflowForm = to.name === 'portal-workflow-forms'
      && delivery.modules?.some((code: string) => ['COLLABORATION_OFFICE', 'ASSET_MANAGEMENT'].includes(code))
    if (delivery.mode === 'customer' && to.path !== '/account/change-password'
        && to.path !== '/admin/delivery-access' && !delivery.routes?.includes(to.path) && !licensedPublicationDetail && !licensedWorkflowForm) {
      return '/admin/delivery-access'
    }
  }
  if (to.path.startsWith('/portal') && !isAdminAuthed()) return '/login'
  if (to.path === '/login' && isAdminAuthed()) return '/portal'
  if (to.path.startsWith('/admin') && to.path !== '/admin/login') {
    if (!isAdminAuthed()) return '/admin/login'
    const requiredPermissions = to.meta?.requiredPermissions
    if (Array.isArray(requiredPermissions) && requiredPermissions.length
        && !hasAdminPermission(...requiredPermissions)) return '/portal'
  }
  if (to.path === '/admin/login' && isAdminAuthed()) return '/admin/overview'
  return true
})

export default router
