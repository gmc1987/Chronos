package com.chronos.education.scheduling.service;

import com.chronos.Idao.IEmployeeAssignmentRepository;
import com.chronos.Idao.IOrganizationRepository;
import com.chronos.security.AccountOrganizationResolver;
import com.chronos.education.scheduling.dao.AcademicTermRepository;
import com.chronos.education.scheduling.dao.AdministrativeClassRepository;
import com.chronos.education.scheduling.dao.BellPeriodRepository;
import com.chronos.education.scheduling.dao.BellScheduleRepository;
import com.chronos.education.scheduling.dao.CourseOfferingRepository;
import com.chronos.education.scheduling.dao.ClassroomRepository;
import com.chronos.education.scheduling.dao.EducationUserBindingRepository;
import com.chronos.education.scheduling.dao.StudentGuardianRepository;
import com.chronos.education.scheduling.dao.StudentProfileRepository;
import com.chronos.education.scheduling.dao.TeacherAcademicProfileRepository;
import com.chronos.education.scheduling.dao.TeachingClassMemberRepository;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.education.scheduling.model.AcademicTerm;
import com.chronos.education.scheduling.model.AdministrativeClass;
import com.chronos.education.scheduling.model.Classroom;
import com.chronos.education.scheduling.model.BellPeriod;
import com.chronos.education.scheduling.model.EducationUserBinding;
import com.chronos.education.scheduling.model.ScheduleEntry;
import com.chronos.education.scheduling.model.ScheduleEntryView;
import com.chronos.education.scheduling.model.ScheduleOccurrenceView;
import com.chronos.education.scheduling.model.StudentGuardianRelation;
import com.chronos.education.scheduling.model.StudentProfile;
import com.chronos.education.scheduling.model.TeacherAcademicProfile;
import com.chronos.model.pojo.EmployeeAssignment;
import com.chronos.portal.spi.PortalContribution;
import com.chronos.portal.spi.PortalContributionProvider;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 为统一门户提供学校概览和当前教师个人课表。 */
@Component
public class EducationPortalContributionProvider implements PortalContributionProvider {
	private final TeacherAcademicProfileRepository teachers;
	private final StudentProfileRepository students;
	private final AdministrativeClassRepository classes;
	private final CourseOfferingRepository offerings;
	private final ClassroomRepository classrooms;
	private final AcademicTermRepository terms;
	private final BellScheduleRepository bellSchedules;
	private final BellPeriodRepository bellPeriods;
	private final SchedulePlanVersionService planVersions;
	private final EducationUserBindingRepository bindings;
	private final TeachingClassMemberRepository teachingClassMembers;
	private final StudentGuardianRepository guardians;
	private final ScheduleOccurrenceService occurrences;
	private final IEmployeeAssignmentRepository employeeAssignments;
	private final IOrganizationRepository organizations;
	private final AccountOrganizationResolver accountOrganizations;

	public EducationPortalContributionProvider(
			TeacherAcademicProfileRepository teachers,
			StudentProfileRepository students,
			AdministrativeClassRepository classes,
			CourseOfferingRepository offerings,
			ClassroomRepository classrooms,
			AcademicTermRepository terms,
			BellScheduleRepository bellSchedules,
			BellPeriodRepository bellPeriods,
			SchedulePlanVersionService planVersions,
			EducationUserBindingRepository bindings,
			TeachingClassMemberRepository teachingClassMembers,
			StudentGuardianRepository guardians,
			ScheduleOccurrenceService occurrences,
			IEmployeeAssignmentRepository employeeAssignments,
			IOrganizationRepository organizations,
			AccountOrganizationResolver accountOrganizations) {
		this.teachers = teachers;
		this.students = students;
		this.classes = classes;
		this.offerings = offerings;
		this.classrooms = classrooms;
		this.terms = terms;
		this.bellSchedules = bellSchedules;
		this.bellPeriods = bellPeriods;
		this.planVersions = planVersions;
		this.bindings = bindings;
		this.teachingClassMembers = teachingClassMembers;
		this.guardians = guardians;
		this.occurrences = occurrences;
		this.employeeAssignments = employeeAssignments;
		this.organizations = organizations;
		this.accountOrganizations = accountOrganizations;
	}

	@Override
	public String providerCode() {
		return "DATA";
	}

	@Override
	@Transactional(readOnly = true)
	public PortalContribution load(String username) {
		Map<String, Object> data = new LinkedHashMap<>();
		Set<String> profileTypes = bindings
				.findByUsernameAndStatusOrderByProfileType(username, "ACTIVE")
				.stream()
				.map(EducationUserBinding::getProfileType)
				.collect(Collectors.toSet());
		data.put("profileTypes", profileTypes.stream().sorted().toList());
		data.put("metrics", List.of(
				metric("教师", teachers.count(), "/admin/education/teachers?page=0&size=20"),
				metric("学生", students.count(), "/admin/education/students?page=0&size=20"),
				metric("班级", classes.count(), "/admin/education/administrative-classes?page=0&size=20"),
				metric("教学任务", offerings.count())));
		data.put("allRoute", "/portal/education/schedule");
		Map<String, StudentContext> contexts = resolveStudentContexts(username);
		String studentId = selectStudentId(contexts, null);
		data.put("mySchedule", List.of());
		currentPortalTerm(username, contexts.get(studentId), resolveTeacherProfileIds(username))
				.ifPresent(term -> loadPersonalSchedule(
						username,
						studentId,
						term.getTermCode(),
						term.getTermName(),
						data));
		loadTeacherSummary(username, data);
		return new PortalContribution(providerCode(), true, "ok", data);
	}

	private void loadTeacherSummary(String username, Map<String, Object> data) {
		Set<String> teacherIds = resolveTeacherProfileIds(username);
		if (teacherIds.isEmpty()) {
			return;
		}
		teachers.findById(teacherIds.iterator().next()).ifPresent(teacher -> {
			long courseCount = offerings.countTeachingOfferings(teacher.getId());
			data.put("teacherSummary", Map.of(
					"teacherName", teacher.getTeacherName(),
					"maxWeeklyLessons", teacher.getMaxWeeklyLessons() == null ? 0 : teacher.getMaxWeeklyLessons(),
					"teachingCourseCount", courseCount,
					"leaveStatus", "暂无待处理请假流程",
					"notificationStatus", "暂无未读通知",
					"aiDescription", "基于个人课表和任教关系生成教务分析"));
		});
	}

	private void loadPersonalSchedule(
			String username,
			String studentId,
			String semesterCode,
			String termName,
			Map<String, Object> data) {
		Map<String, CourseOffering> byId = offerings
				.findBySemesterCodeOrderByOfferingCode(semesterCode)
				.stream()
				.collect(Collectors.toMap(CourseOffering::getId, value -> value));
		Map<String, Classroom> classroomById = classrooms.findAll().stream()
				.collect(Collectors.toMap(Classroom::getId, value -> value));
		Set<String> allowedOfferingIds = studentId == null
				? resolvePersonalOfferingIds(username, byId) : studentOfferingIds(studentId);
		data.put("termName", termName);
		// 门户只消费最近发布版本，防止排课员正在编辑的草稿提前对用户可见。
		data.put("mySchedule", planVersions.latestPublishedEntries(semesterCode).stream()
				.filter(entry -> !"CANCELLED".equals(entry.getStatus()))
				.filter(entry -> allowedOfferingIds.contains(entry.getOfferingId()))
				.map(entry -> scheduleItem(
						entry,
						byId.get(entry.getOfferingId()),
						classroomById.get(entry.getClassroomId())))
				.toList());
	}

	private Set<String> resolvePersonalOfferingIds(
			String username,
			Map<String, CourseOffering> byId) {
		Set<String> result = new java.util.HashSet<>();
		List<EducationUserBinding> activeBindings = bindings
				.findByUsernameAndStatusOrderByProfileType(username, "ACTIVE");
		for (EducationUserBinding binding : activeBindings) {
			switch (binding.getProfileType()) {
				case "TEACHER" -> byId.values().stream()
						.filter(item -> item.includesTeacher(binding.getProfileId()))
						.map(CourseOffering::getId)
						.forEach(result::add);
				case "STUDENT" -> addStudentOfferings(binding.getProfileId(), result);
				case "PARENT" -> guardians.findByParentIdOrderByCreateTime(binding.getProfileId()).stream()
						.map(item -> item.getStudentId())
						.forEach(studentId -> addStudentOfferings(studentId, result));
				default -> {
					// 数据库约束会拒绝未知类型；这里容错以避免单条脏数据拖垮整个门户。
				}
			}
		}

		return result;
	}

	/**
	 * 返回当前账号可以切换查看的学生身份。响应只包含课表选择所需字段，
	 * 不向家长门户暴露手机号、性别等学生隐私信息。
	 */
	@Transactional(readOnly = true)
	public List<Map<String, Object>> studentContexts(String username) {
		return studentContextViews(resolveStudentContexts(username));
	}

	/** 根据账号和可选学生身份返回最近发布课表，禁止横向查询其他学生。 */
	@Transactional(readOnly = true)
	public Map<String, Object> personalSchedule(
			String username,
			String requestedStudentId,
			LocalDate date) {
		Map<String, StudentContext> contexts = resolveStudentContexts(username);
		String selectedStudentId = selectStudentId(contexts, requestedStudentId);
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("selectedStudentId", selectedStudentId == null ? "" : selectedStudentId);
		data.put("studentContexts", studentContextViews(contexts));
		Set<String> allTeacherIds = resolveTeacherProfileIds(username);
		Set<String> occurrenceTeacherIds = selectedStudentId == null
				? allTeacherIds
				: Set.of();
		data.put("headTeacherClassCount", allTeacherIds.stream()
				.flatMap(id -> classes.findByHeadTeacherId(id).stream())
				.map(value -> value.getId())
				.distinct()
				.count());

		currentPortalTerm(username, contexts.get(selectedStudentId), allTeacherIds)
				.ifPresentOrElse(term -> {
					LocalDate selectedDate = date == null ? LocalDate.now() : date;
					Map<String, CourseOffering> byId = offerings
							.findBySemesterCodeOrderByOfferingCode(term.getTermCode())
							.stream()
							.collect(Collectors.toMap(CourseOffering::getId, value -> value));
					Map<String, Classroom> classroomById = classrooms.findAll().stream()
							.collect(Collectors.toMap(Classroom::getId, value -> value));
					Set<String> allowedOfferingIds = selectedStudentId == null
							? resolvePersonalOfferingIds(username, byId)
							: studentOfferingIds(selectedStudentId);
					Set<String> teacherIds = occurrenceTeacherIds;
					Map<String, String> teacherNames = teacherNameById();
					data.put("termName", term.getTermName());
					List<ScheduleEntry> published = planVersions.latestPublishedEntries(term.getTermCode());
					data.put("schedule", published.stream()
							.filter(entry -> !"CANCELLED".equals(entry.getStatus()))
							.filter(entry -> allowedOfferingIds.contains(entry.getOfferingId()))
							.map(entry -> scheduleItem(
									entry,
									byId.get(entry.getOfferingId()),
									classroomById.get(entry.getClassroomId())))
							.toList());
					data.put("selectedDate", selectedDate);
					data.put("occurrences", occurrences
							.publishedOccurrences(term.getTermCode(), selectedDate, published)
							.stream()
							.filter(item -> canViewOccurrence(
									item,
									allowedOfferingIds,
									teacherIds))
							.map(item -> occurrenceItem(item, byId, teacherNames))
							.toList());
				}, () -> {
					data.put("termName", "");
					data.put("schedule", List.of());
					data.put("selectedDate", date == null ? LocalDate.now() : date);
					data.put("occurrences", List.of());
				});
		return data;
	}

	/**
	 * 返回最多 31 天的个人日期课表。代课教师按日期例外中的实际教师匹配，
	 * 避免只能看到原任课教师课表、却看不到本人临时代课任务。
	 */
	@Transactional(readOnly = true)
	public Map<String, Object> personalScheduleCalendar(
			String username,
			String requestedStudentId,
			LocalDate startDate,
			LocalDate endDate) {
		if (startDate == null || endDate == null || endDate.isBefore(startDate)) {
			throw new IllegalArgumentException("课表日期范围不正确");
		}
		if (ChronoUnit.DAYS.between(startDate, endDate) > 30) {
			throw new IllegalArgumentException("单次最多查询31天课表");
		}

		Map<String, StudentContext> contexts = resolveStudentContexts(username);
		String selectedStudentId = selectStudentId(contexts, requestedStudentId);
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("selectedStudentId", selectedStudentId == null ? "" : selectedStudentId);
		result.put("studentContexts", studentContextViews(contexts));
		result.put("startDate", startDate);
		result.put("endDate", endDate);

		currentPortalTerm(username, contexts.get(selectedStudentId), resolveTeacherProfileIds(username))
				.ifPresentOrElse(term -> {
					Map<String, CourseOffering> byId = offerings
							.findBySemesterCodeOrderByOfferingCode(term.getTermCode())
							.stream()
							.collect(Collectors.toMap(CourseOffering::getId, value -> value));
					Map<String, Classroom> classroomById = classrooms.findAll().stream()
							.collect(Collectors.toMap(Classroom::getId, value -> value));
					Set<String> allowedOfferingIds = selectedStudentId == null
							? resolvePersonalOfferingIds(username, byId)
							: studentOfferingIds(selectedStudentId);
					Set<String> teacherIds = selectedStudentId == null
							? resolveTeacherProfileIds(username)
							: Set.of();
					Map<String, String> teacherNames = teacherNameById();
					Map<String, Map<Integer, BellPeriod>> periodsByCampus =
							periodsByCampus(term.getId());
					List<ScheduleEntry> published = planVersions
							.latestPublishedEntries(term.getTermCode());
					List<Map<String, Object>> values = startDate.datesUntil(endDate.plusDays(1))
							.flatMap(date -> occurrences
									.publishedOccurrences(term.getTermCode(), date, published)
									.stream())
							.filter(item -> canViewOccurrence(
									item,
									allowedOfferingIds,
									teacherIds))
							.map(item -> occurrenceItem(item, byId, teacherNames))
							.map(item -> withLessonTimes(
									item,
									byId,
									classroomById,
									periodsByCampus))
							.toList();
					result.put("termName", term.getTermName());
					result.put("occurrences", values);
				}, () -> {
					result.put("termName", "");
					result.put("occurrences", List.of());
				});
		return result;
	}

	private boolean canViewOccurrence(
			ScheduleOccurrenceView occurrence,
			Set<String> allowedOfferingIds,
			Set<String> teacherIds) {
		return allowedOfferingIds.contains(occurrence.entry().offeringId())
				|| occurrence.substituteTeacherId() != null
				&& teacherIds.contains(occurrence.substituteTeacherId());
	}

	private Map<String, Object> occurrenceItem(
			ScheduleOccurrenceView occurrence,
			Map<String, CourseOffering> offeringById,
			Map<String, String> teacherNames) {
		CourseOffering offering = offeringById.get(occurrence.entry().offeringId());
		String originalTeacherId = offering == null ? "" : offering.getTeacherId();
		String effectiveTeacherId = occurrence.substituteTeacherId() == null
				? originalTeacherId
				: occurrence.substituteTeacherId();
		String effectiveTeacherName = occurrence.substituteTeacherId() == null ? occurrence.entry().teacherName()
				: teacherNames.getOrDefault(effectiveTeacherId, effectiveTeacherId)
						+ (offering == null || offering.getCoTeacherName() == null ? "" : "、" + offering.getCoTeacherName());
		Map<String, Object> value = new LinkedHashMap<>();
		value.put("occurrenceKey", occurrence.occurrenceKey());
		value.put("date", occurrence.date());
		value.put("entry", occurrence.entry());
		value.put("occurrenceStatus", occurrence.occurrenceStatus());
		value.put("exceptionType", occurrence.exceptionType());
		value.put("exceptionId", occurrence.exceptionId());
		value.put("reason", occurrence.reason());
		value.put("effectivePeriodNo", occurrence.effectivePeriodNo());
		value.put("effectiveClassroomId", occurrence.effectiveClassroomId());
		value.put("effectiveTeacherId", effectiveTeacherId);
		value.put("effectiveTeacherName", effectiveTeacherName);
		value.put("substituteTeacherId", occurrence.substituteTeacherId());
		return value;
	}

	private Map<String, Map<Integer, BellPeriod>> periodsByCampus(String termId) {
		Map<String, Map<Integer, BellPeriod>> result = new LinkedHashMap<>();
		bellSchedules.findByAcademicTermIdOrderByScheduleName(termId).stream()
				.filter(item -> Boolean.TRUE.equals(item.getDefaultSchedule()))
				.filter(item -> "ACTIVE".equals(item.getStatus()))
				.forEach(schedule -> result.putIfAbsent(
						schedule.getCampusId(),
						bellPeriods.findByBellScheduleIdOrderByPeriodNo(schedule.getId()).stream()
								.collect(Collectors.toMap(
										BellPeriod::getPeriodNo,
										value -> value,
										(first, ignored) -> first,
										LinkedHashMap::new))));
		return result;
	}

	private Map<String, Object> withLessonTimes(
			Map<String, Object> occurrence,
			Map<String, CourseOffering> offeringById,
			Map<String, Classroom> classroomById,
			Map<String, Map<Integer, BellPeriod>> periodsByCampus) {
		ScheduleEntryView entry = (ScheduleEntryView) occurrence.get("entry");
		CourseOffering offering = offeringById.get(entry.offeringId());
		Classroom classroom = classroomById.get((String) occurrence.get("effectiveClassroomId"));
		String campusId = offering != null && offering.getCampusId() != null
				? offering.getCampusId()
				: classroom == null ? null : classroom.getCampusId();
		Map<Integer, BellPeriod> periods = periodsByCampus.get(campusId);
		Integer startPeriodNo = (Integer) occurrence.get("effectivePeriodNo");
		int duration = entry.durationPeriods() == null ? 1 : Math.max(1, entry.durationPeriods());
		BellPeriod start = periods == null ? null : periods.get(startPeriodNo);
		BellPeriod end = periods == null ? null : periods.get(startPeriodNo + duration - 1);
		occurrence.put("startTime", start == null ? "" : start.getStartTime().toString());
		occurrence.put("endTime", end == null ? "" : end.getEndTime().toString());
		return occurrence;
	}

	private Map<String, String> teacherNameById() {
		return teachers.findAll().stream().collect(Collectors.toMap(
				value -> value.getId(),
				value -> value.getTeacherName()));
	}

	private Set<String> resolveTeacherProfileIds(String username) {
		Set<String> result = bindings
				.findByUsernameAndStatusOrderByProfileType(username, "ACTIVE")
				.stream()
				.filter(item -> "TEACHER".equals(item.getProfileType()))
				.map(EducationUserBinding::getProfileId)
				.collect(Collectors.toSet());
		return result;
	}

	private Optional<AcademicTerm> currentPortalTerm(String username, StudentContext student, Set<String> teacherIds) {
		// 门户按已绑定学籍或教师的有效主任职选期，不能取整个系统最新启用的学期。
		Optional<String> organizationId = student != null
				? Optional.ofNullable(student.student().getAdministrativeClassId())
						.flatMap(classes::findById).map(AdministrativeClass::getCampusId)
				: teacherIds.stream().sorted()
						.map(teachers::findById).flatMap(Optional::stream)
						.filter(teacher -> Boolean.TRUE.equals(teacher.getEnabled()))
						.map(TeacherAcademicProfile::getEmployeeId)
						.filter(java.util.Objects::nonNull)
						.map(id -> employeeAssignments.findCurrentPrimaryAssignment(id, LocalDate.now()))
						.flatMap(Optional::stream).map(EmployeeAssignment::getOrganizationId).findFirst()
						.or(() -> teacherIds.isEmpty() ? Optional.empty()
								: Optional.ofNullable(accountOrganizations.uniqueOrganizationId(username)));
		return organizationId.flatMap(organizations::findById)
				.filter(org -> Integer.valueOf(1).equals(org.getStatus()))
				.flatMap(org -> {
					var parent = "CAMPUS".equals(org.getOrganizationType()) ? org.getParentOrgId() : null;
					if (parent != null && !Integer.valueOf(1).equals(parent.getStatus())) {
						return Optional.empty();
					}
					return terms.findFirstByOrganizationIdAndCurrentTermTrueAndStatusOrderByStartDateDesc(org.getId(), "ACTIVE")
							.or(() -> parent == null ? Optional.empty()
									: terms.findFirstByOrganizationIdAndCurrentTermTrueAndStatusOrderByStartDateDesc(parent.getId(), "ACTIVE"));
				});
	}

	private Map<String, StudentContext> resolveStudentContexts(String username) {
		Map<String, StudentContext> contexts = new LinkedHashMap<>();
		List<EducationUserBinding> activeBindings = bindings
				.findByUsernameAndStatusOrderByProfileType(username, "ACTIVE");
		for (EducationUserBinding binding : activeBindings) {
			if ("STUDENT".equals(binding.getProfileType())) {
				students.findById(binding.getProfileId()).ifPresent(student -> contexts.put(
						student.getId(),
						new StudentContext(student, "本人", true)));
			}
			if ("PARENT".equals(binding.getProfileType())) {
				for (StudentGuardianRelation relation : guardians
						.findByParentIdOrderByCreateTime(binding.getProfileId())) {
					students.findById(relation.getStudentId()).ifPresent(student -> contexts.put(
							student.getId(),
							new StudentContext(
									student,
									relation.getRelationship(),
									Boolean.TRUE.equals(relation.getPrimaryGuardian()))));
				}
			}
		}
		return contexts;
	}

	private List<Map<String, Object>> studentContextViews(
			Map<String, StudentContext> contexts) {
		return contexts.values().stream()
				.sorted(studentContextComparator())
				.map(context -> Map.<String, Object>of(
						"studentId", context.student().getId(),
						"studentNo", context.student().getStudentNo(),
						"studentName", context.student().getStudentName(),
						"relationship", context.relationship(),
						"primary", context.primary()))
				.toList();
	}

	private Comparator<StudentContext> studentContextComparator() {
		return Comparator.comparing(StudentContext::primary)
				.reversed()
				.thenComparing(context -> context.student().getStudentNo())
				.thenComparing(context -> context.student().getId());
	}

	private String selectStudentId(
			Map<String, StudentContext> contexts,
			String requestedStudentId) {
		if (requestedStudentId != null && !requestedStudentId.isBlank()) {
			if (!contexts.containsKey(requestedStudentId)) {
				throw new AccessDeniedException("无权查看该学生课表");
			}
			return requestedStudentId;
		}
		return contexts.values().stream()
				.sorted(studentContextComparator())
				.map(context -> context.student().getId())
				.findFirst()
				.orElse(null);
	}

	private Set<String> studentOfferingIds(String studentId) {
		Set<String> result = new java.util.HashSet<>();
		addStudentOfferings(studentId, result);
		return result;
	}

	private record StudentContext(
			StudentProfile student,
			String relationship,
			boolean primary) {
	}

	private void addStudentOfferings(String studentId, Set<String> target) {
		students.findById(studentId)
				.filter(student -> "ACTIVE".equals(student.getEnrollmentStatus()))
				.map(StudentProfile::getAdministrativeClassId)
				.ifPresent(classId -> offerings.findByAdministrativeClassIdAndTeacherOptionalTrueAndStatus(classId, "ACTIVE")
						.forEach(offering -> target.add(offering.getId())));
		teachingClassMembers.findByStudentIdAndEnrollmentStatus(studentId, "ENROLLED").stream()
				.map(item -> item.getOfferingId())
				.forEach(target::add);
	}

	private Map<String, Object> metric(String label, long value, String route) {
		return Map.of("label", label, "value", value, "route", route);
	}

	private Map<String, Object> metric(String label, long value) {
		return Map.of("label", label, "value", value);
	}

	private Map<String, Object> scheduleItem(
			ScheduleEntry entry,
			CourseOffering offering,
			Classroom classroom) {
		Map<String, Object> value = new LinkedHashMap<>();
		value.put("id", entry.getId());
		value.put("courseName", offering == null ? "未知课程" : offering.getCourseName());
		value.put("teachingClassName", offering == null ? "" : offering.getTeachingClassName());
		value.put("classroomName", classroom == null ? "" : classroom.getRoomName());
		value.put("dayOfWeek", entry.getDayOfWeek());
		value.put("periodNo", entry.getPeriodNo());
		value.put("durationPeriods", entry.getDurationPeriods());
		value.put("weekPattern", entry.getWeekPattern());
		value.put("startWeek", entry.getStartWeek());
		value.put("endWeek", entry.getEndWeek());
		value.put("status", entry.getStatus());
		return value;
	}
}
