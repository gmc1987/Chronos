package com.chronos.education.scheduling.service;

import com.chronos.education.scheduling.dao.AdministrativeClassRepository;
import com.chronos.education.scheduling.dao.ClassroomRepository;
import com.chronos.education.scheduling.dao.CourseOfferingRepository;
import com.chronos.education.scheduling.dao.EducationUserBindingRepository;
import com.chronos.education.scheduling.dao.ScheduleEntryRepository;
import com.chronos.education.scheduling.dao.StudentProfileRepository;
import com.chronos.education.scheduling.dao.StudentGuardianRepository;
import com.chronos.education.scheduling.dao.TeacherAcademicProfileRepository;
import com.chronos.education.scheduling.dao.TeacherTeachingAssignmentRepository;
import com.chronos.education.scheduling.dao.TeachingClassMemberRepository;
import com.chronos.education.scheduling.model.AdministrativeClass;
import com.chronos.education.scheduling.model.Classroom;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.education.scheduling.model.EducationDataScope;
import com.chronos.education.scheduling.model.EducationUserBinding;
import com.chronos.education.scheduling.model.StudentProfile;
import com.chronos.education.scheduling.model.StudentGuardianRelation;
import com.chronos.education.scheduling.model.TeacherAcademicProfile;
import com.chronos.education.scheduling.model.TeacherTeachingAssignment;
import com.chronos.education.scheduling.model.TeachingClassMember;
import com.chronos.education.scheduling.model.ScheduleEntry;
import com.chronos.education.scheduling.model.TeacherTimeConstraint;
import com.chronos.model.vo.DataScopeContext;
import com.chronos.Idao.IOrganizationRepository;
import com.chronos.Idao.IEmployeeAssignmentRepository;
import com.chronos.model.pojo.Organization;
import com.chronos.service.iService.IDataScopeService;
import java.util.HashSet;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * 把 IAM 的行业无关范围转换为教育资源范围。
 *
 * <p>本班级来自班主任关系和任教关系；本年级来自任教范围；本教研组使用
 * 教师档案的部门作为当前阶段的教研组边界。后续引入独立 SubjectGroup
 * 实体时，只需替换这里的解析，不需要改变 IAM 数据结构。</p>
 */
@Service
@Transactional(readOnly = true)
public class EducationDataScopeService {
	private static final String CLASS_RESOURCE = "EDUCATION_CLASS";
	private static final String GRADE_RESOURCE = "EDUCATION_GRADE";
	private final IDataScopeService platformScopes;
	private final TeacherAcademicProfileRepository teachers;
	private final TeacherTeachingAssignmentRepository assignments;
	private final AdministrativeClassRepository classes;
	private final StudentProfileRepository students;
	private final StudentGuardianRepository guardians;
	private final EducationUserBindingRepository bindings;
	private final CourseOfferingRepository offerings;
	private final TeachingClassMemberRepository members;
	private final ClassroomRepository classrooms;
	private final ScheduleEntryRepository scheduleEntries;
	private final IOrganizationRepository organizations;
	private final IEmployeeAssignmentRepository employeeAssignments;

	@Autowired
	public EducationDataScopeService(
			IDataScopeService platformScopes,
			TeacherAcademicProfileRepository teachers,
			TeacherTeachingAssignmentRepository assignments,
			AdministrativeClassRepository classes,
			StudentProfileRepository students,
			StudentGuardianRepository guardians,
			EducationUserBindingRepository bindings,
			CourseOfferingRepository offerings,
			TeachingClassMemberRepository members,
			ClassroomRepository classrooms,
			ScheduleEntryRepository scheduleEntries,
			IOrganizationRepository organizations,
			IEmployeeAssignmentRepository employeeAssignments) {
		this.platformScopes = platformScopes;
		this.teachers = teachers;
		this.assignments = assignments;
		this.classes = classes;
		this.students = students;
		this.guardians = guardians;
		this.bindings = bindings;
		this.offerings = offerings;
		this.members = members;
		this.classrooms = classrooms;
		this.scheduleEntries = scheduleEntries;
		this.organizations = organizations;
		this.employeeAssignments = employeeAssignments;
	}

	public EducationDataScopeService(
			IDataScopeService platformScopes,
			TeacherAcademicProfileRepository teachers,
			TeacherTeachingAssignmentRepository assignments,
			AdministrativeClassRepository classes,
			StudentProfileRepository students,
			StudentGuardianRepository guardians,
			EducationUserBindingRepository bindings,
			CourseOfferingRepository offerings,
			TeachingClassMemberRepository members,
			ClassroomRepository classrooms,
			ScheduleEntryRepository scheduleEntries,
			IOrganizationRepository organizations) {
		this(platformScopes, teachers, assignments, classes, students, guardians, bindings,
				offerings, members, classrooms, scheduleEntries, organizations, null);
	}

	public EducationDataScopeService(
			IDataScopeService platformScopes,
			TeacherAcademicProfileRepository teachers,
			TeacherTeachingAssignmentRepository assignments,
			AdministrativeClassRepository classes,
			StudentProfileRepository students,
			StudentGuardianRepository guardians,
			CourseOfferingRepository offerings,
			ClassroomRepository classrooms,
			ScheduleEntryRepository scheduleEntries) {
		this(platformScopes, teachers, assignments, classes, students, guardians, null,
				offerings, null, classrooms, scheduleEntries, null, null);
	}

	public EducationDataScopeService(
			IDataScopeService platformScopes,
			TeacherAcademicProfileRepository teachers,
			TeacherTeachingAssignmentRepository assignments,
			AdministrativeClassRepository classes,
			StudentProfileRepository students,
			StudentGuardianRepository guardians,
			EducationUserBindingRepository bindings,
			CourseOfferingRepository offerings,
			TeachingClassMemberRepository members,
			ClassroomRepository classrooms,
			ScheduleEntryRepository scheduleEntries) {
		this(platformScopes, teachers, assignments, classes, students, guardians, bindings,
				offerings, members, classrooms, scheduleEntries, null, null);
	}

	public EducationDataScope resolve(String username) {
		DataScopeContext platform = platformScopes.resolve(username);
		if (platform.fullAccess()) {
			return new EducationDataScope(
					true,
					Set.of(),
					Set.of(),
					Set.of(),
					Set.of(),
					Set.of(),
					Set.of());
		}
		Set<String> schoolIds = new HashSet<>();
		Set<String> campusIds = new HashSet<>();
		for (String organizationId : platform.organizationIds()) {
			Organization organization = organizations == null
					? null
					: organizations.findById(organizationId).orElse(null);
			if (organization == null) {
				// An organization id without a resolvable organization record is not
				// sufficient evidence of a school or campus boundary.
				continue;
			} else if ("CAMPUS".equals(organization.getOrganizationType())) {
				campusIds.add(organizationId);
				if (organization != null && organization.getParentOrgId() != null) {
					schoolIds.add(organization.getParentOrgId().getId());
				}
			} else {
				schoolIds.add(organizationId);
				// Some schools use their own organization ID as the campus ID in
				// teaching records. Keep that school visible while still excluding
				// records belonging to every other school.
				campusIds.add(organizationId);
				campusIds.addAll(organizations.findByParentOrgId_Id(organizationId).stream()
						.filter(child -> "CAMPUS".equals(child.getOrganizationType()))
						.map(Organization::getId)
						.toList());
			}
		}
		Set<String> gradeIds = new HashSet<>(platform.resourceIds()
				.getOrDefault(GRADE_RESOURCE, Set.of()));
		Set<String> classIds = new HashSet<>(platform.resourceIds()
				.getOrDefault(CLASS_RESOURCE, Set.of()));
		Set<String> teacherIds = new HashSet<>();
		Set<String> studentIds = new HashSet<>();
		(bindings == null ? List.<EducationUserBinding>of()
				: bindings.findByUsernameAndStatusOrderByProfileType(username, "ACTIVE")).stream()
				.filter(binding -> "STUDENT".equals(binding.getProfileType()))
				.map(EducationUserBinding::getProfileId)
				.forEach(studentIds::add);
		if (!campusIds.isEmpty()) {
			classIds.addAll(classes.findByCampusIdIn(campusIds.stream().toList()).stream()
					.map(AdministrativeClass::getId)
					.toList());
		}
		TeacherAcademicProfile currentTeacher = platform.employeeId() == null
				? null
				: teachers.findByEmployeeId(platform.employeeId()).orElse(null);
		if (currentTeacher != null && bindings != null) {
			String teacherProfileId = currentTeacher.getId();
			// 教育身份以有效绑定为准；员工关系不能重新授予已撤销的教师数据范围。
			if (bindings.findByUsernameAndProfileTypeAndStatus(username, "TEACHER", "ACTIVE")
					.map(EducationUserBinding::getProfileId)
					.filter(teacherProfileId::equals)
					.isEmpty()) {
				currentTeacher = null;
			}
		}
		if (currentTeacher == null) {
			return new EducationDataScope(
					false,
					Set.copyOf(schoolIds),
					Set.copyOf(campusIds),
					Set.copyOf(gradeIds),
					Set.copyOf(classIds),
					Set.copyOf(teacherIds),
					Set.copyOf(studentIds));
		}
		teacherIds.add(currentTeacher.getId());
		Set<String> scopeTypes = platform.scopeTypes();
		if (scopeTypes.contains("EDUCATION_SUBJECT_GROUP")
				|| scopeTypes.contains("DEPARTMENT")
				|| scopeTypes.contains("DEPARTMENT_AND_CHILDREN")) {
			List<TeacherAcademicProfile> groupTeachers = currentTeacher.getDepartmentId() == null
					? List.of(currentTeacher)
					: teachers.findByDepartmentIdAndEnabledTrueOrderByTeacherNo(
							currentTeacher.getDepartmentId());
			teacherIds.addAll(groupTeachers.stream()
					.map(TeacherAcademicProfile::getId)
					.toList());
		}
		List<TeacherTeachingAssignment> teachingScopes = assignments
				.findByTeacherIdInAndEnabledTrue(teacherIds.stream().toList());
		if (scopeTypes.contains("EDUCATION_CLASS")
				|| scopeTypes.contains("EDUCATION_SUBJECT_GROUP")) {
			classIds.addAll(teachingScopes.stream()
					.map(TeacherTeachingAssignment::getAdministrativeClassId)
					.filter(value -> value != null && !value.isBlank())
					.toList());
			for (String teacherId : teacherIds) {
				classIds.addAll(classes.findByHeadTeacherId(teacherId).stream()
						.map(AdministrativeClass::getId)
						.toList());
			}
		}
		if (scopeTypes.contains("EDUCATION_GRADE")
				|| scopeTypes.contains("EDUCATION_SUBJECT_GROUP")) {
			gradeIds.addAll(teachingScopes.stream()
					.map(TeacherTeachingAssignment::getGradeId)
					.filter(value -> value != null && !value.isBlank())
					.toList());
		}
		return new EducationDataScope(
				false,
				Set.copyOf(schoolIds),
				Set.copyOf(campusIds),
				Set.copyOf(gradeIds),
				Set.copyOf(classIds),
				Set.copyOf(teacherIds),
				Set.copyOf(studentIds));
	}

	/** 防止调用方绕过列表过滤后，凭已知主键读取或修改其他班级数据。 */
	public void assertClassAccess(EducationDataScope scope, String classId) {
		AdministrativeClass administrativeClass = classes.findById(classId)
				.orElseThrow(() -> new IllegalArgumentException("行政班不存在"));
		if (scope.fullAccess()
				|| scope.administrativeClassIds().contains(classId)
				|| (administrativeClass.getGradeId() != null && scope.gradeIds().contains(administrativeClass.getGradeId()))
				|| (administrativeClass.getCampusId() != null && scope.campusIds().contains(administrativeClass.getCampusId()))) {
			return;
		}
		throw new AccessDeniedException("无权访问该班级数据");
	}

	public String requireSingleClassCampus(Set<String> classIds) {
		var records = classes.findAllById(classIds);
		Set<String> campusIds = records.stream()
				.map(AdministrativeClass::getCampusId)
				.filter(id -> id != null && !id.isBlank())
				.collect(java.util.stream.Collectors.toSet());
		if (records.size() != classIds.size() || campusIds.size() != 1
				|| records.stream().anyMatch(value -> !campusIds.contains(value.getCampusId()))) {
			throw new IllegalArgumentException("线上家长会需要选择归属同一机构的学生范围");
		}
		return campusIds.iterator().next();
	}

	public void assertClassUpdate(
			EducationDataScope scope,
			String classId,
			String targetGradeId) {
		AdministrativeClass current = classes.findById(classId)
				.orElseThrow(() -> new IllegalArgumentException("行政班不存在"));
		assertClassAccess(scope, classId);
		if (!scope.fullAccess()
				&& !Objects.equals(current.getGradeId(), targetGradeId)
				&& (targetGradeId == null || !scope.gradeIds().contains(targetGradeId))) {
			throw new AccessDeniedException("无权将班级移动到该年级");
		}
	}

	/** 学生写操作同时校验原记录和目标班级，避免通过转班字段越权。 */
	public void assertStudentAccess(EducationDataScope scope, String studentId) {
		StudentProfile student = students.findById(studentId)
				.orElseThrow(() -> new IllegalArgumentException("学生不存在"));
		if (canAccessStudent(scope, student)) {
			return;
		}
		throw new AccessDeniedException("无权访问该学生数据");
	}

	public void assertStudentInSchool(EducationDataScope scope, String schoolId, StudentProfile student) {
		var campuses = scheduleOrganizationCampuses(scope, schoolId);
		if (!studentInCampuses(student, campuses)) {
			throw new AccessDeniedException("学生不属于所选学校");
		}
	}

	public boolean studentInCampuses(StudentProfile student, Set<String> campuses) {
		return student.getAdministrativeClassId() != null && classes.findById(student.getAdministrativeClassId())
				.map(item -> item.getCampusId() != null && campuses.contains(item.getCampusId())).orElse(false);
	}

	public boolean canAccessStudent(EducationDataScope scope, StudentProfile student) {
		return scope.fullAccess()
				|| scope.studentIds().contains(student.getId())
				|| (student.getAdministrativeClassId() != null && scope.administrativeClassIds().contains(student.getAdministrativeClassId()))
				|| (student.getGradeId() != null && scope.gradeIds().contains(student.getGradeId()));
	}

	public boolean canAccessStudent(EducationDataScope scope, String studentId) {
		return studentId != null && students.findById(studentId)
				.map(student -> canAccessStudent(scope, student))
				.orElse(false);
	}

	public void assertGuardianAccess(EducationDataScope scope, String relationId) {
		StudentGuardianRelation relation = guardians.findById(relationId)
				.orElseThrow(() -> new IllegalArgumentException("监护关系不存在"));
		assertStudentAccess(scope, relation.getStudentId());
	}

	public List<StudentGuardianRelation> visibleGuardians(
			EducationDataScope scope,
			List<StudentGuardianRelation> relations) {
		if (scope.fullAccess()) {
			return relations;
		}
		return relations.stream()
				.filter(relation -> students.findById(relation.getStudentId())
						.map(student -> canAccessStudent(scope, student))
						.orElse(false))
				.toList();
	}

	public List<TeachingClassMember> visibleMembers(
			EducationDataScope scope,
			List<TeachingClassMember> classMembers) {
		if (scope.fullAccess()) {
			return classMembers;
		}
		return classMembers.stream()
				.filter(member -> students.findById(member.getStudentId())
						.map(student -> canAccessStudent(scope, student))
						.orElse(false))
				.toList();
	}

	public void assertTeachingAssignmentAccess(
			EducationDataScope scope,
			TeacherTeachingAssignment assignment) {
		if (scope.fullAccess()
				|| scope.teacherIds().contains(assignment.getTeacherId())
				|| (assignment.getAdministrativeClassId() != null
						&& scope.administrativeClassIds().contains(assignment.getAdministrativeClassId()))
				|| (assignment.getGradeId() != null && scope.gradeIds().contains(assignment.getGradeId()))) {
			return;
		}
		throw new AccessDeniedException("无权访问该任教关系");
	}

	public void assertTeachingAssignmentAccess(
			EducationDataScope scope,
			String assignmentId) {
		TeacherTeachingAssignment assignment = assignments.findById(assignmentId)
				.orElseThrow(() -> new IllegalArgumentException("任教关系不存在"));
		assertTeachingAssignmentAccess(scope, assignment);
	}

	public void assertTeacherAccess(EducationDataScope scope, String teacherId) {
		if (canAccessTeacher(scope, teacherId)) {
			return;
		}
		throw new AccessDeniedException("无权访问该教师数据");
	}

	public boolean teacherBelongsToTerm(TeacherAcademicProfile teacher, String termId, Set<String> campuses) {
		return (teacher.getDepartmentId() != null && campuses.contains(teacher.getDepartmentId()))
				|| (employeeAssignments != null
						&& employeeAssignments.findCurrentAssignments(teacher.getEmployeeId(), LocalDate.now()).stream()
								.anyMatch(assignment -> campuses.contains(assignment.getOrganizationId())))
				|| assignments.findByTeacherIdAndEnabledTrue(teacher.getId()).stream()
						.anyMatch(assignment -> termId.equals(assignment.getAcademicTermId()));
	}

	public List<TeacherAcademicProfile> schedulingTeacherOptions(String termId, Set<String> campuses) {
		if (campuses.isEmpty()) {
			return List.of();
		}
		// 首条教学任务的教师也必须可选，按任职或学期任教关系判断所属范围。
		return teachers.findSchedulingTeacherOptions(campuses, termId, LocalDate.now());
	}

	public String activeCoTeacherName(String teacherId, String termId, Set<String> campuses) {
		var teacher = teachers.findById(teacherId)
				.filter(value -> Boolean.TRUE.equals(value.getEnabled())
						&& "ACTIVE".equals(value.getEmploymentStatus()))
				.orElseThrow(() -> new IllegalArgumentException("协同教师不可用"));
		if (!teacherBelongsToTerm(teacher, termId, campuses)) {
			throw new AccessDeniedException("协同教师不属于当前学期的机构范围");
		}
		return teacher.getTeacherName();
	}

	public void assertTeacherForTerm(EducationDataScope scope, String teacherId, String termId, Set<String> campuses) {
		assertTeacherAccess(scope, teacherId);
		var teacher = teachers.findById(teacherId)
				.orElseThrow(() -> new IllegalArgumentException("教师不存在"));
		if (!teacherBelongsToTerm(teacher, termId, campuses)) {
			throw new AccessDeniedException("教师不属于所选机构学期");
		}
	}

	public boolean classroomInCampuses(String classroomId, Set<String> campuses) {
		return classrooms.findById(classroomId)
				.map(classroom -> classroom.getCampusId() != null && campuses.contains(classroom.getCampusId()))
				.orElse(false);
	}

	public boolean canAccessTeacher(EducationDataScope scope, String teacherId) {
		return scope.fullAccess()
				|| scope.teacherIds().contains(teacherId)
				|| !scope.campusIds().isEmpty()
				&& offerings.existsByTeacherIdAndCampusIdIn(
						teacherId,
						scope.campusIds().stream().toList());
	}

	public void assertFullAccess(EducationDataScope scope) {
		if (!scope.fullAccess()) {
			throw new AccessDeniedException("该操作需要全校数据权限");
		}
	}

	public void assertSchoolAccess(EducationDataScope scope, String schoolId) {
		if (scope.fullAccess() || scope.schoolIds().contains(schoolId)) {
			return;
		}
		throw new AccessDeniedException("无权访问该学校督导数据");
	}

	public Set<String> scheduleReviewCampuses(String username, String organizationId) {
		DataScopeContext scope = platformScopes.resolve(username);
		if (scope.fullAccess()) {
			return null;
		}
		// 候选方案覆盖整个学期所属机构，不能用校区权限推导全校审核权限。
		if (organizationId == null || !scope.organizationIds().contains(organizationId)) {
			throw new AccessDeniedException("无权访问该机构的排课候选方案");
		}
		Set<String> campuses = new HashSet<>();
		campuses.add(organizationId);
		organizations.findByParentOrgId_Id(organizationId).stream()
				.filter(item -> "CAMPUS".equals(item.getOrganizationType()) && Integer.valueOf(1).equals(item.getStatus()))
				.map(Organization::getId)
				.forEach(campuses::add);
		return campuses;
	}

	public void assertCampusAccess(EducationDataScope scope, String campusId) {
		if (scope.fullAccess() || scope.campusIds().contains(campusId)) {
			return;
		}
		throw new AccessDeniedException("无权访问该校区督导数据");
	}

	public Set<String> scheduleOrganizationCampuses(EducationDataScope scope, String organizationId) {
		if (organizationId == null || organizationId.isBlank()) return null;
		if (!scope.fullAccess() && !scope.schoolIds().contains(organizationId)
				&& !scope.campusIds().contains(organizationId)) {
			throw new AccessDeniedException("无权查询该机构的课表");
		}
		Set<String> campusIds = new HashSet<>();
		if (scope.fullAccess() || scope.campusIds().contains(organizationId)) {
			campusIds.add(organizationId);
		}
		organizations.findByParentOrgId_Id(organizationId).stream()
				.filter(item -> "CAMPUS".equals(item.getOrganizationType()))
				.filter(item -> scope.fullAccess() || scope.campusIds().contains(item.getId()))
				.map(Organization::getId)
				.forEach(campusIds::add);
		return campusIds;
	}

	public String requireSingleSchool(EducationDataScope scope) {
		if (scope.fullAccess() || scope.schoolIds().size() != 1) {
			throw new AccessDeniedException("当前数据范围无法确定唯一学校");
		}
		return scope.schoolIds().iterator().next();
	}

	public String requireSchoolForCampus(EducationDataScope scope, String campusId) {
		// 早期行政班数据把学校 ID 直接写入 campus_id；仅在该 ID 确实是学校且
		// 当前账号有学校范围时兼容，避免家校通知创建被误判为越权。
		if (organizations != null) {
			Organization organization = organizations.findById(campusId).orElse(null);
			if (organization != null && "SCHOOL".equals(organization.getOrganizationType())) {
				if (scope.fullAccess() || scope.schoolIds().contains(organization.getId())) {
					return organization.getId();
				}
				throw new AccessDeniedException("无权访问该学校");
			}
		}
		if (!scope.fullAccess()) {
			assertCampusAccess(scope, campusId);
			return requireSingleSchool(scope);
		}
		if (organizations != null) {
			return organizations.findById(campusId)
					.map(Organization::getParentOrgId)
					.map(Organization::getId)
					.orElseThrow(() -> new AccessDeniedException("校区未关联学校"));
		}
		throw new AccessDeniedException("当前数据范围无法解析学校");
	}

	public List<CourseOffering> visibleOfferings(
			EducationDataScope scope,
			List<CourseOffering> values) {
		if (scope.fullAccess()) {
			return values;
		}
		return values.stream()
				.filter(value -> canAccessOffering(scope, value))
				.toList();
	}

	public List<Classroom> visibleClassrooms(
			EducationDataScope scope,
			List<Classroom> values) {
		if (scope.fullAccess()) {
			return values;
		}
		return values.stream()
				.filter(value -> value.getCampusId() != null
						&& scope.campusIds().contains(value.getCampusId()))
				.toList();
	}

	public List<TeacherTimeConstraint> visibleTeacherConstraints(
			EducationDataScope scope,
			List<TeacherTimeConstraint> values) {
		if (scope.fullAccess()) {
			return values;
		}
		return values.stream()
				.filter(value -> scope.teacherIds().contains(value.getTeacherId()))
				.toList();
	}

	public void assertOfferingAccess(EducationDataScope scope, String offeringId) {
		CourseOffering offering = offerings.findById(offeringId)
				.orElseThrow(() -> new IllegalArgumentException("教学任务不存在"));
		assertOfferingAccess(scope, offering);
	}

	public void assertOfferingAccess(EducationDataScope scope, CourseOffering offering) {
		if (scope.fullAccess() || canAccessOffering(scope, offering)) {
			return;
		}
		throw new AccessDeniedException("无权访问该教学任务");
	}

	public void assertCourseAccess(EducationDataScope scope, String courseId) {
		if (courseId == null || courseId.isBlank()) {
			assertFullAccess(scope);
			return;
		}

		if (scope.fullAccess() || offerings.findByCourseCode(courseId).stream()
				.anyMatch(offering -> canAccessOffering(scope, offering))) return;
		throw new AccessDeniedException("无权访问该课程数据");
	}

	/**
	 * Terms are only visible when at least one real offering in the term is
	 * visible to the caller. This prevents term/calendar endpoints from
	 * becoming an unscoped back door into another campus.
	 */
	public void assertTermAccess(EducationDataScope scope, String semesterCode) {
		if (scope.fullAccess()) return;
		if (semesterCode == null || semesterCode.isBlank()
				|| visibleOfferings(scope, offerings.findBySemesterCodeOrderByOfferingCode(semesterCode)).isEmpty()) {
			throw new AccessDeniedException("无权访问该学期数据");
		}
	}

	public boolean canAccessCourse(EducationDataScope scope, String courseId) {
		return courseId != null && (scope.fullAccess()
				|| offerings.findByCourseCode(courseId).stream()
				.anyMatch(offering -> canAccessOffering(scope, offering)));
	}

	public void assertClassroomAccess(EducationDataScope scope, String classroomId) {
		Classroom classroom = classrooms.findById(classroomId)
				.orElseThrow(() -> new IllegalArgumentException("教室不存在"));
		assertClassroomAccess(scope, classroom);
	}

	public void assertClassroomAccess(EducationDataScope scope, Classroom classroom) {
		if (scope.fullAccess()
				|| classroom.getCampusId() != null
				&& scope.campusIds().contains(classroom.getCampusId())) {
			return;
		}
		throw new AccessDeniedException("无权访问该教室");
	}

	/** 教室申请只补充本人有效任职学校的教室权限，不扩大其他教务数据范围。 */
	public void assertReservableClassroom(String username, String classroomId) {
		Classroom classroom = classrooms.findById(classroomId)
				.orElseThrow(() -> new IllegalArgumentException("教室不存在"));
		if (!Boolean.TRUE.equals(classroom.getEnabled())) {
			throw new IllegalArgumentException("教室已停用");
		}
		if (!canReserveClassroom(username, classroom)) {
			throw new AccessDeniedException("无权申请该教室");
		}
	}

	public boolean canReserveClassroom(String username, Classroom classroom) {
		EducationDataScope scope = resolve(username);
		if (scope.fullAccess() || classroom.getCampusId() != null
				&& scope.campusIds().contains(classroom.getCampusId())) {
			return true;
		}
		return classroom.getCampusId() != null
				&& reservableCampusIds(username).contains(classroom.getCampusId());
	}

	public Set<String> reservableCampusIds(String username) {
		Set<String> campusIds = new HashSet<>(resolve(username).campusIds());
		if (employeeAssignments == null || bindings == null
				|| organizations == null) {
			return campusIds;
		}
		String employeeId = platformScopes.resolve(username).employeeId();
		if (employeeId == null || bindings.findByUsernameAndProfileTypeAndStatus(
				username, "TEACHER", "ACTIVE")
				.flatMap(binding -> teachers.findById(binding.getProfileId()))
				.filter(teacher -> employeeId.equals(teacher.getEmployeeId())
						&& Boolean.TRUE.equals(teacher.getEnabled()))
				.isEmpty()) {
			return campusIds;
		}
		employeeAssignments.findCurrentPrimaryAssignment(employeeId, LocalDate.now())
				.ifPresent(assignment -> {
					Organization school = organizations.findById(assignment.getOrganizationId()).orElse(null);
					if (school == null || !Integer.valueOf(1).equals(school.getStatus())) {
						return;
					}
					campusIds.add(school.getId());
					campusIds.addAll(organizations.findByParentOrgId_Id(school.getId()).stream()
							.filter(child -> "CAMPUS".equals(child.getOrganizationType())
									&& Integer.valueOf(1).equals(child.getStatus()))
							.map(Organization::getId)
							.toList());
				});
		return Set.copyOf(campusIds);
	}

	public void assertScheduleEntryAccess(EducationDataScope scope, String entryId) {
		ScheduleEntry entry = scheduleEntries.findById(entryId)
				.orElseThrow(() -> new IllegalArgumentException("课表项不存在"));
		assertOfferingAccess(scope, entry.getOfferingId());
		if (entry.getClassroomId() != null) assertClassroomAccess(scope, entry.getClassroomId());
	}

	public boolean canAccessOffering(EducationDataScope scope, CourseOffering offering) {
		return (offering.getCampusId() != null
				&& scope.campusIds().contains(offering.getCampusId()))
				|| offering.teachingTeacherIds().stream().anyMatch(scope.teacherIds()::contains)
				|| members != null && scope.studentIds().stream()
				.anyMatch(studentId -> members.findByOfferingIdAndStudentId(
						offering.getId(), studentId)
						.map(member -> "ACTIVE".equals(member.getEnrollmentStatus())
								|| "ENROLLED".equals(member.getEnrollmentStatus()))
						.orElse(false));
	}

	/** 管理端课表查询只能使用调用者确实拥有的数据维度。 */
	public void assertScheduleDimensionAccess(
			EducationDataScope scope,
			String dimension,
			String targetId) {
		if (scope.fullAccess()) {
			return;
		}
		String normalized = dimension == null || dimension.isBlank()
				? "ALL"
				: dimension.trim().toUpperCase();
		switch (normalized) {
			case "TEACHER" -> assertTeacherAccess(scope, targetId);
			case "STUDENT" -> assertStudentAccess(scope, targetId);
			case "ADMIN_CLASS" -> assertClassAccess(scope, targetId);
			case "TEACHING_CLASS" -> assertOfferingAccess(scope, targetId);
			case "CLASSROOM" -> assertClassroomAccess(scope, targetId);
			default -> throw new AccessDeniedException("无权按该维度查询全校课表");
		}
	}
}
