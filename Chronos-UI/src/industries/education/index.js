// 行业页面也按路由拆包，未启用教育模板时不会进入核心首屏包。
const AdminClassroomReservations = () => import('../../modules/education/pages/AdminClassroomReservations.vue')
const AdminClassroomManagement = () => import('../../modules/education/pages/AdminClassroomManagement.vue')
const AdminTeachingHours = () => import('../../modules/education/pages/AdminTeachingHours.vue')
const AdminClassScheduling = () => import('../../modules/education/pages/AdminClassScheduling.vue')
const AdminSchedulingAi = () => import('../../modules/education/pages/AdminSchedulingAi.vue')
const AdminExamCenter = () => import('../../modules/education/pages/AdminExamCenter.vue')
const AdminExamInvigilation = () => import('../../modules/education/pages/AdminExamInvigilation.vue')
const AdminExamRooms = () => import('../../modules/education/pages/AdminExamRooms.vue')
const AdminExamPaperAnalysis = () => import('../../modules/education/pages/AdminExamPaperAnalysis.vue')
const AdminAcademicTerms = () => import('../../modules/education/pages/AdminAcademicTerms.vue')
const AdminHolidays = () => import('../../modules/education/pages/AdminHolidays.vue')
const AdminCourses = () => import('../../modules/education/pages/AdminCourses.vue')
const AdminMajors = () => import('../../modules/education/pages/AdminMajors.vue')
const AdminAdministrativeClasses = () => import('../../modules/education/pages/AdminAdministrativeClasses.vue')
const TeacherPersonnelWorkbench = () => import('../../modules/education/pages/TeacherPersonnelWorkbench.vue')
const AdminTeachers = () => import('../../modules/education/pages/AdminTeachers.vue')
const AdminStudents = () => import('../../modules/education/pages/AdminStudents.vue')
const AdminStudentServices = () => import('../../modules/education/pages/AdminStudentServices.vue')
const AdminAdmissions = () => import('../../modules/education/pages/AdminAdmissions.vue')
const AdminGrades = () => import('../../modules/education/pages/AdminGrades.vue')
const AdminSubjects = () => import('../../modules/education/pages/AdminSubjects.vue')
const AdminParents = () => import('../../modules/education/pages/AdminParents.vue')
const AdminTeachingAssignments = () => import('../../modules/education/pages/AdminTeachingAssignments.vue')
const AdminKnowledgeBases = () => import('../../modules/education/pages/AdminKnowledgeBases.vue')
const AdminEducationAgents = () => import('../../modules/education/pages/AdminEducationAgents.vue')
const AdminTeachingClassMembers = () => import('../../modules/education/pages/AdminTeachingClassMembers.vue')
const AdminTeachingCenter = () => import('../../modules/education/pages/AdminTeachingCenter.vue')
const AdminTermCoursePlans = () => import('../../modules/education/pages/AdminTermCoursePlans.vue')
const AdminAcademicLifecycle = () => import('../../modules/education/pages/AdminAcademicLifecycle.vue')
const AdminInternships = () => import('../../modules/education/pages/AdminInternships.vue')
const AdminTeachingPlan = () => import('../../modules/education/pages/AdminTeachingPlan.vue')
const AdminLessonPlans = () => import('../../modules/education/pages/AdminLessonPlans.vue')
const AdminPreparation = () => import('../../modules/education/pages/AdminPreparation.vue')
const AdminCourseware = () => import('../../modules/education/pages/AdminCourseware.vue')
const AdminMaterials = () => import('../../modules/education/pages/AdminMaterials.vue')
const AdminQuestionBank = () => import('../../modules/education/pages/AdminQuestionBank.vue')
const AdminKnowledgePoints = () => import('../../modules/education/pages/AdminKnowledgePoints.vue')
const AdminResearch = () => import('../../modules/education/pages/AdminResearch.vue')
const AdminMistakes = () => import('../../modules/education/pages/AdminMistakes.vue')
const PortalTeachingCenter = () => import('../../modules/education/pages/PortalTeachingCenter.vue')
const AdminMeetings = () => import('../../modules/education/pages/AdminMeetings.vue')
const AdminMeetingRooms = () => import('../../modules/education/pages/AdminMeetingRooms.vue')

export const educationIndustry = {
  code: 'EDUCATION',
  routes: [
    { path: '/admin/education/terms', name: 'admin-education-terms', component: AdminAcademicTerms },
    { path: '/admin/education/holidays', name: 'admin-education-holidays', component: AdminHolidays },
    { path: '/admin/education/courses', name: 'admin-education-courses', component: AdminCourses },
    { path: '/admin/education/majors', name: 'admin-education-majors', component: AdminMajors },
    { path: '/admin/education/classroom-management', name: 'admin-education-classroom-management', component: AdminClassroomManagement },
    { path: '/admin/education/classroom-reservations', name: 'admin-education-classroom-reservations', component: AdminClassroomReservations,
      meta: { requiredPermissions: ['education:resource:venue:view', 'education:resource:venue:manage'] } },
    { path: '/admin/education/classes', name: 'admin-education-classes', component: AdminAdministrativeClasses },
    { path: '/admin/education/teacher-personnel', name: 'admin-education-teacher-personnel', component: TeacherPersonnelWorkbench },
    { path: '/admin/education/teachers', name: 'admin-education-teachers', component: AdminTeachers },
    { path: '/admin/education/students', name: 'admin-education-students', component: AdminStudents },
    { path: '/admin/education/student-services', name: 'admin-education-student-services', component: AdminStudentServices },
    { path: '/admin/education/admissions', name: 'admin-education-admissions', component: AdminAdmissions },
    { path: '/admin/education/grades', name: 'admin-education-grades', component: AdminGrades },
    { path: '/admin/education/subjects', name: 'admin-education-subjects', component: AdminSubjects },
    { path: '/admin/education/parents', name: 'admin-education-parents', component: AdminParents },
    { path: '/admin/education/teaching-assignments', name: 'admin-education-teaching-assignments', component: AdminTeachingAssignments },
    { path: '/admin/education/exam/plans', name: 'admin-education-exam-plans', component: AdminExamCenter },
    { path: '/admin/education/exam/invigilation', name: 'admin-education-exam-invigilation', component: AdminExamInvigilation },
    { path: '/admin/education/exam/rooms', name: 'admin-education-exam-rooms', component: AdminExamRooms },
    { path: '/admin/education/exam/paper-analysis', name: 'admin-education-exam-paper-analysis', component: AdminExamPaperAnalysis },
    { path: '/admin/education/meeting/manage', name: 'admin-education-meetings', component: AdminMeetings },
    { path: '/admin/education/meeting/rooms', name: 'admin-education-meeting-rooms', component: AdminMeetingRooms },
    { path: '/admin/education/knowledge', name: 'admin-education-knowledge', component: AdminKnowledgeBases },
    { path: '/admin/education/agents', name: 'admin-education-agents', component: AdminEducationAgents },
    { path: '/admin/education/teaching-class-members', name: 'admin-education-teaching-class-members', component: AdminTeachingClassMembers },
    { path: '/admin/education/teaching-center', name: 'admin-education-teaching-center', component: AdminTeachingCenter },
    { path: '/admin/education/academic-lifecycle', name: 'admin-education-academic-lifecycle', component: AdminAcademicLifecycle,
      props: { section: 'programs' }, meta: { requiredPermissions: ['education:academic-program:view'] } },
    { path: '/admin/education/term-course-plans', name: 'admin-education-term-course-plans', component: AdminTermCoursePlans,
      meta: { requiredPermissions: ['education:term-course-plan:view', 'education:term-course-plan:manage'] } },
    { path: '/admin/education/term-registrations', name: 'admin-education-term-registrations', component: AdminAcademicLifecycle,
      props: { section: 'registrations' }, meta: { requiredPermissions: ['education:term-registration:view'] } },
    { path: '/admin/education/course-enrollments', name: 'admin-education-course-enrollments', component: AdminAcademicLifecycle,
      props: { section: 'enrollments' }, meta: { requiredPermissions: ['education:course-enrollment:view'] } },
    { path: '/admin/education/graduation-audits', name: 'admin-education-graduation-audits', component: AdminAcademicLifecycle,
      props: { section: 'graduation' }, meta: { requiredPermissions: ['education:graduation-audit:view'] } },
    { path: '/admin/education/internships', name: 'admin-education-internships', component: AdminInternships,
      meta: { requiredPermissions: ['education:internship:view'] } },
    { path: '/admin/education/teaching-hours', name: 'admin-education-teaching-hours', component: AdminTeachingHours,
      meta: { requiredPermissions: ['education:scheduling:view', 'education:scheduling:manage'] } },
    {
      path: '/admin/education/scheduling',
      name: 'admin-education-class-scheduling',
      component: AdminClassScheduling,
      meta: { requiredPermissions: ['education:scheduling:view', 'education:scheduling:manage'] },
    },
    {
      path: '/admin/education/scheduling/ai',
      name: 'admin-education-scheduling-ai',
      component: AdminSchedulingAi,
      meta: { requiredPermissions: ['education:scheduling:ai:use', 'education:scheduling:manage'] },
    },
  ],
  branding: {
    systemName: '智慧校园教务协同平台',
    shortName: 'Chronos 教育',
    portalSubtitle: '智慧校园',
    loginTitle: '智慧校园教务协同平台',
    loginSubtitle: '使用学校统一身份账号登录',
    organizationLabel: '学校/校区',
    departmentLabel: '院系',
    employeeLabel: '教职工',
  },
  organizationTypes: [
    { code: 'EDUCATION_GROUP', name: '教育集团', sortOrder: 10 },
    { code: 'SCHOOL', name: '学校', sortOrder: 20 },
    { code: 'CAMPUS', name: '校区', sortOrder: 30 },
    { code: 'COLLEGE', name: '学院', sortOrder: 40 },
    { code: 'DEPARTMENT', name: '系部', sortOrder: 50 },
  ],
  departmentTypes: [
    { code: 'ADMINISTRATIVE', name: '行政部门', sortOrder: 10 },
    { code: 'ACADEMIC', name: '教学单位', sortOrder: 20 },
    { code: 'RESEARCH', name: '科研机构', sortOrder: 30 },
    { code: 'SUPPORT', name: '教辅单位', sortOrder: 40 },
    { code: 'DEPARTMENT', name: '其他单位', sortOrder: 50 },
  ],
  positionCategories: [
    { code: 'TEACHING', name: '教学', sortOrder: 10 },
    { code: 'RESEARCH', name: '科研', sortOrder: 20 },
    { code: 'ADMINISTRATIVE', name: '行政', sortOrder: 30 },
    { code: 'STUDENT_AFFAIRS', name: '学生工作', sortOrder: 40 },
    { code: 'LOGISTICS', name: '后勤', sortOrder: 50 },
  ],
}
