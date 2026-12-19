package com.chronos.education.scheduling.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chronos.education.scheduling.dao.ClassroomRepository;
import com.chronos.education.scheduling.dao.AdministrativeClassRepository;
import com.chronos.education.scheduling.dao.ClassroomUnavailableSlotRepository;
import com.chronos.education.scheduling.dao.CourseOfferingRepository;
import com.chronos.education.scheduling.dao.CourseCatalogRepository;
import com.chronos.education.scheduling.dao.ScheduleEntryRepository;
import com.chronos.education.scheduling.dao.StudentProfileRepository;
import com.chronos.education.scheduling.dao.TeacherTimeConstraintRepository;
import com.chronos.education.scheduling.dao.TeachingClassMemberRepository;
import com.chronos.education.scheduling.model.Classroom;
import com.chronos.education.scheduling.model.ClassroomUnavailableSlot;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.education.scheduling.model.ScheduleEntry;
import com.chronos.education.scheduling.model.ScheduleEntryCommand;
import com.chronos.education.scheduling.model.ScheduleEntryView;
import com.chronos.education.scheduling.model.TeacherTimeConstraint;

@Service
public class ClassSchedulingService {
	private final CourseOfferingRepository offerings;
	private final AdministrativeClassRepository administrativeClasses;
	private final ClassroomRepository classrooms;
	private final ClassroomUnavailableSlotRepository unavailableSlots;
	private final ScheduleEntryRepository entries;
	private final TeacherTimeConstraintRepository teacherConstraints;
	private final TeachingClassMemberRepository teachingClassMembers;
	private final StudentProfileRepository students;
	private final AcademicCalendarService academicCalendar;
	private final ExamResourceReservationService examReservations;
	private final EducationResourceTransactionLock resourceLock;
	private final SchedulePlanVersionService versionService;
	private final SchedulePolicyService schedulePolicies;
	private final CourseCatalogRepository courseCatalog;

	public ClassSchedulingService(
			CourseOfferingRepository offerings,
			AdministrativeClassRepository administrativeClasses,
			ClassroomRepository classrooms,
			ClassroomUnavailableSlotRepository unavailableSlots,
			ScheduleEntryRepository entries,
			TeacherTimeConstraintRepository teacherConstraints,
			TeachingClassMemberRepository teachingClassMembers,
			StudentProfileRepository students,
			AcademicCalendarService academicCalendar,
			ExamResourceReservationService examReservations,
			EducationResourceTransactionLock resourceLock,
			SchedulePlanVersionService versionService, SchedulePolicyService schedulePolicies,
			CourseCatalogRepository courseCatalog) {
		this.offerings = offerings;
		this.administrativeClasses = administrativeClasses;
		this.classrooms = classrooms;
		this.unavailableSlots = unavailableSlots;
		this.entries = entries;
		this.teacherConstraints = teacherConstraints;
		this.teachingClassMembers = teachingClassMembers;
		this.students = students;
		this.academicCalendar = academicCalendar;
		this.examReservations = examReservations;
		this.resourceLock = resourceLock;
		this.versionService = versionService;
		this.schedulePolicies = schedulePolicies;
		this.courseCatalog = courseCatalog;
	}

	@Transactional(readOnly = true)
	public List<CourseOffering> offerings(String semesterCode) {
		return offerings.findBySemesterCodeOrderByOfferingCode(required(semesterCode, "学期编码"));
	}

	@Transactional(readOnly = true)
	public Page<CourseOffering> offerings(String semesterCode, int page, int size) {
		return offerings.findBySemesterCodeOrderByOfferingCode(
				required(semesterCode, "学期编码"), pageable(page, size));
	}

	@Transactional
	public CourseOffering saveOffering(String id, CourseOffering command) {
		validateOffering(command);
		resourceLock.lockSemester(command.getSemesterCode().trim());
		CourseOffering value = id == null
				? new CourseOffering()
				: offerings.findById(id).orElseThrow(() -> new IllegalArgumentException("教学任务不存在"));
		if (!CourseOffering.isSchedulingOffering(value.getStatus()) || !CourseOffering.isSchedulingOffering(command.getStatus())) {
			throw new IllegalArgumentException("专用教学班由所属业务模块维护");
		}
		if ("COMBINED".equals(value.getOfferingMode())
				&& !value.getStudentCount().equals(command.getStudentCount())) {
			throw new IllegalStateException("合班课人数由来源行政班同步，不能手工修改");
		}
		if ("COMBINED".equals(value.getOfferingMode())
				&& (!java.util.Objects.equals(value.getCampusId(), command.getCampusId())
						|| !value.getSemesterCode().equals(command.getSemesterCode()))) {
			throw new IllegalStateException("合班课不能直接变更校区或学期，请重新创建教学任务");
		}
		if (value.getTermCoursePlanId() != null
				&& (!java.util.Objects.equals(value.getSemesterCode(), command.getSemesterCode())
					|| !java.util.Objects.equals(value.getAdministrativeClassId(), command.getAdministrativeClassId())
					|| !java.util.Objects.equals(value.getCourseCode(), command.getCourseCode())
					|| !java.util.Objects.equals(value.getCampusId(), command.getCampusId()))) {
			throw new IllegalArgumentException("开课计划生成的任务不能变更学期、机构、行政班或课程");
		}
		String coTeacherId = command.isTeacherOptional() ? null
				: command.getCoTeacherId() == null ? value.getCoTeacherId()
				: command.getCoTeacherId().isBlank() ? null : command.getCoTeacherId().trim();
		if (coTeacherId != null && coTeacherId.equals(command.getTeacherId().trim())) {
			throw new IllegalArgumentException("主讲教师和协同教师不能是同一人");
		}
		if (value.getCoTeacherId() != null && (!value.getSemesterCode().equals(command.getSemesterCode().trim())
				|| !java.util.Objects.equals(value.getCampusId(), command.getCampusId()))) {
			throw new IllegalArgumentException("共同授课任务不能直接变更学期或校区，请重新创建教学任务");
		}
		boolean fixedScopeChanged = value.isTeacherOptional() != command.isTeacherOptional()
				|| value.isTeacherOptional() && (!java.util.Objects.equals(value.getAdministrativeClassId(), command.getAdministrativeClassId())
					|| !java.util.Objects.equals(value.getCampusId(), command.getCampusId())
					|| !java.util.Objects.equals(value.getSemesterCode(), command.getSemesterCode()));
		if (command.isTeacherOptional() && ("COMBINED".equals(value.getOfferingMode()) || value.getTermCoursePlanId() != null)) {
			throw new IllegalArgumentException("请为行政班单独建立无需教师的教学任务");
		}
		boolean teachingTeamChanged = fixedScopeChanged || !java.util.Objects.equals(coTeacherId, value.getCoTeacherId())
				|| coTeacherId != null && !command.getTeacherId().trim().equals(value.getTeacherId());
		if (id != null && teachingTeamChanged && (entries.countByOfferingId(id) > 0
				|| versionService.latestPublishedEntries(value.getSemesterCode()).stream()
					.anyMatch(entry -> id.equals(entry.getOfferingId())))) {
			throw new IllegalStateException("教学任务已进入草稿或已发布课表，请先清理相关排课再调整共同授课教师");
		}
		value.setSemesterCode(command.getSemesterCode().trim());
		value.setOfferingCode(command.getOfferingCode().trim());
		value.setCourseCode(command.getCourseCode().trim());
		value.setCourseName(command.getCourseName().trim());
		value.setTeachingClassName(command.getTeachingClassName().trim());
		if (command.getCoTeacherId() != null || command.isTeacherOptional()) {
			value.setCoTeacherId(coTeacherId);
			value.setCoTeacherName(coTeacherId == null ? null : required(command.getCoTeacherName(), "协同教师姓名"));
		}
		value.setTeacherOptional(command.isTeacherOptional());
		value.setTeacherId(command.isTeacherOptional() ? null : command.getTeacherId().trim());
		value.setTeacherName(command.isTeacherOptional() ? "无需教师" : command.getTeacherName().trim());
		value.setStudentCount(command.getStudentCount());
		value.setWeeklyLessons(command.getWeeklyLessons());
		value.setPreferredDurationPeriods(command.getPreferredDurationPeriods() == null
				? 1
				: command.getPreferredDurationPeriods());
		value.setWeekPattern(command.getWeekPattern() == null ? "ALL" : command.getWeekPattern());
		value.setRequiredRoomType(command.getRequiredRoomType());
		value.setRequiredEquipmentCodes(command.getRequiredEquipmentCodes());
		value.setCampusId(command.getCampusId());
		value.setAdministrativeClassId(command.getAdministrativeClassId());
		value.setStatus(command.getStatus() == null ? "ACTIVE" : command.getStatus());
		return offerings.save(value);
	}

	@Transactional
	public List<ScheduleEntryView> createFixedClassPeriods(
			com.chronos.education.scheduling.model.FixedClassPeriodCommand command,
			com.chronos.education.scheduling.model.CourseCatalog course, Set<String> campuses) {
		String semester = required(command.semesterCode(), "学期编码");
		resourceLock.lockSemester(semester);
		// 全校模式使用学期的服务端机构范围，避免受前端班级列表和手选上限影响。
		var classes = command.allClasses()
				? administrativeClasses.findByCampusIdInAndStatusOrderByClassCodeAsc(campuses, "ACTIVE")
				: command.classIds().stream().distinct().map(classId -> administrativeClasses.findById(classId)
						.orElseThrow(() -> new IllegalArgumentException("行政班不存在"))).toList();
		if (classes.isEmpty()) {
			throw new IllegalArgumentException("当前机构没有可排课的启用行政班");
		}
		List<ScheduleEntryView> created = new java.util.ArrayList<>();
		Map<String, ScheduleEntry> scheduledByOffering = entries.findBySemesterCodeOrderByDayOfWeekAscPeriodNoAsc(semester)
				.stream().filter(entry -> !"CANCELLED".equals(entry.getStatus()))
				.collect(Collectors.toMap(ScheduleEntry::getOfferingId, entry -> entry, (first, second) -> first));
		for (var administrativeClass : classes) {
			String classId = administrativeClass.getId();
			if (!campuses.contains(administrativeClass.getCampusId()) || !"ACTIVE".equals(administrativeClass.getStatus())) {
				throw new IllegalArgumentException("行政班不属于本次排课范围或未启用");
			}
			CourseOffering offering = fixedOffering(semester, course, administrativeClass);
			var existing = scheduledByOffering.get(offering.getId());
			if (existing != null) {
				if (java.util.Objects.equals(existing.getDayOfWeek(), command.dayOfWeek())
						&& java.util.Objects.equals(existing.getPeriodNo(), command.periodNo())
						&& java.util.Objects.equals(existing.getStartWeek(), command.startWeek())
						&& java.util.Objects.equals(existing.getEndWeek(), command.endWeek())
						&& existing.getClassroomId() == null) {
					created.add(view(existing));
					continue;
				}
				throw new IllegalStateException(administrativeClass.getClassName() + "已存在同课程固定排课，请在周课表调整");
			}
			created.add(saveEntry(null, new ScheduleEntryCommand(semester, offering.getId(), null,
					command.dayOfWeek(), command.periodNo(), 1, "ALL", command.startWeek(), command.endWeek(), true, null)));
		}
		return created;
	}

	public void lockFixedActivityRules(String semesterCode) {
		resourceLock.lockSemester(semesterCode);
	}

	public void assertActivitySlot(String semesterCode, CourseOffering offering, int day, int period, int duration) {
		if (!schedulePolicies.resolve(semesterCode).permits(offering, day, period, duration)) {
			throw new IllegalStateException("该节次已保留给学校固定活动");
		}
	}

	private CourseOffering fixedOffering(String semester,
			com.chronos.education.scheduling.model.CourseCatalog course,
			com.chronos.education.scheduling.model.AdministrativeClass administrativeClass) {
		String classId = administrativeClass.getId();
		String code = "FIX-" + java.util.UUID.nameUUIDFromBytes(
				(classId + ":" + course.getId()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
		CourseOffering offering = offerings.findBySemesterCodeAndOfferingCode(semester, code).orElseGet(() -> {
			CourseOffering draft = new CourseOffering();
			draft.setSemesterCode(semester);
			draft.setOfferingCode(code);
			draft.setCourseCode(course.getCourseCode());
			draft.setCourseName(course.getCourseName());
			String name = administrativeClass.getClassName() + "-" + course.getCourseName();
			draft.setTeachingClassName(name.substring(0, Math.min(name.length(), 128)));
			draft.setTeacherOptional(true);
			draft.setCampusId(administrativeClass.getCampusId());
			draft.setAdministrativeClassId(classId);
			draft.setStudentCount(Math.toIntExact(students.findByAdministrativeClassId(classId).stream()
					.filter(student -> "ACTIVE".equals(student.getEnrollmentStatus()))
					.count()));
			draft.setWeeklyLessons(1);
			return saveOffering(null, draft);
		});
		if (!offering.isTeacherOptional() || !classId.equals(offering.getAdministrativeClassId())) {
			throw new IllegalStateException("固定教学任务编码已被占用");
		}
		return offering;
	}

	/** Prepare locked activities for candidate generation without writing schedule entries. */
	List<ScheduleEntry> candidateActivityBaseline(com.chronos.education.scheduling.model.AcademicTerm term,
			Set<String> campuses, com.chronos.education.scheduling.model.SchedulePolicy policy,
			List<ScheduleEntry> baseline) {
		String semester = term.getTermCode();
		var classes = administrativeClasses.findByCampusIdInAndStatusOrderByClassCodeAsc(campuses, "ACTIVE");
		if (classes.isEmpty()) {
			throw new IllegalStateException("当前学校没有启用的行政班，无法安排全校固定活动");
		}
		Map<String, ScheduleEntry> activityByOffering = new java.util.LinkedHashMap<>();
		var existingByOffering = baseline.stream().filter(entry -> !"CANCELLED".equals(entry.getStatus()))
				.collect(Collectors.groupingBy(ScheduleEntry::getOfferingId));
		for (var slot : policy.getActivitySlots()) {
			var course = courseCatalog.findById(slot.courseId())
					.filter(value -> Boolean.TRUE.equals(value.getEnabled()))
					.filter(value -> java.util.Objects.equals(slot.courseCode(), value.getCourseCode()))
					.filter(value -> value.getOrganizationId() == null || campuses.contains(value.getOrganizationId()))
					.orElseThrow(() -> new IllegalStateException("固定活动课程已停用或发生变化，请重新保存规则"));
			for (var administrativeClass : classes) {
				academicCalendar.validateSchedulingSlot(semester, administrativeClass.getCampusId(), slot.periodNo(), 1);
				var offering = fixedOffering(semester, course, administrativeClass);
				var existing = existingByOffering.getOrDefault(offering.getId(), List.of());
				if (existing.size() > 1) {
					throw new IllegalStateException(administrativeClass.getClassName() + "有多条同课程固定课，请先核对周课表");
				}
				var activity = new ScheduleEntry();
				if (!existing.isEmpty()) {
					var old = existing.getFirst();
					activity.setId(old.getId());
					activity.setClassroomId(old.getClassroomId());
					activity.setRecordVersion(old.getRecordVersion());
				}
				activity.setSemesterCode(semester);
				activity.setOfferingId(offering.getId());
				activity.setDayOfWeek(slot.dayOfWeek());
				activity.setPeriodNo(slot.periodNo());
				activity.setDurationPeriods(1);
				activity.setStartWeek(1);
				activity.setEndWeek(term.getWeekCount());
				activity.setWeekPattern("ALL");
				activity.setLocked(true);
				activityByOffering.put(offering.getId(), activity);
			}
		}
		List<ScheduleEntry> result = baseline.stream()
				.filter(entry -> "CANCELLED".equals(entry.getStatus()) || !activityByOffering.containsKey(entry.getOfferingId()))
				.collect(Collectors.toCollection(java.util.ArrayList::new));
		result.addAll(activityByOffering.values());
		return result;
	}

	@Transactional
	public void deleteOffering(String id) {
		if (entries.countByOfferingId(id) > 0) {
			throw new IllegalStateException("教学任务已有课表安排，不能删除");
		}
		var offering = offerings.findById(id).orElseThrow(() -> new IllegalArgumentException("教学任务不存在"));
		if (!CourseOffering.isSchedulingOffering(offering.getStatus())) {
			throw new IllegalArgumentException("专用教学班由所属业务模块维护");
		}
		if ("COMBINED".equals(offering.getOfferingMode())) {
			throw new IllegalStateException("合班教学任务需先解除来源班级，不能直接删除");
		}
		offerings.deleteById(id);
	}

	@Transactional(readOnly = true)
	public List<Classroom> classrooms() {
		return classrooms.findByEnabledTrueOrderByRoomCode();
	}

	@Transactional(readOnly = true)
	public Page<Classroom> classrooms(int page, int size) {
		return classrooms.findByEnabledTrueOrderByRoomCode(pageable(page, size));
	}

	@Transactional
	public Classroom saveClassroom(String id, Classroom command) {
		Classroom value = id == null
				? new Classroom()
				: classrooms.findById(id).orElseThrow(() -> new IllegalArgumentException("教室不存在"));
		value.setRoomCode(required(command.getRoomCode(), "教室编码"));
		value.setRoomName(required(command.getRoomName(), "教室名称"));
		if (id != null && !java.util.Objects.equals(value.getCampusId(), command.getCampusId())) {
			throw new IllegalArgumentException("教室所属校区不可修改");
		}
		value.setCampusId(command.getCampusId());
		if (value.getFloorId() == null) value.setBuildingName(command.getBuildingName());
		value.setCapacity(positive(command.getCapacity(), "教室容量"));
		String oldType = value.getRoomType();
		String type = command.getRoomType() == null ? "STANDARD" : command.getRoomType().strip();
		value.setRoomType(type);
		boolean teachingDefault = Classroom.defaultsToTeaching(type);
		boolean sameType = id != null && type.equals(oldType);
		value.setSchedulingEnabled(command.getSchedulingEnabled() != null ? command.getSchedulingEnabled()
				: sameType ? value.getSchedulingEnabled() : teachingDefault);
		value.setExamEnabled(command.getExamEnabled() != null ? command.getExamEnabled()
				: sameType ? value.getExamEnabled() : teachingDefault);
		value.setEquipmentCodes(command.getEquipmentCodes());
		value.setEnabled(command.getEnabled() == null || command.getEnabled());
		return classrooms.save(value);
	}

	@Transactional
	public void deleteClassroom(String id) {
		if (entries.countByClassroomId(id) > 0 || classrooms.hasOtherBusinessReferences(id)) {
			throw new IllegalStateException("场地已被业务记录引用，请停用场地");
		}
		classrooms.deleteById(id);
	}

	@Transactional(readOnly = true)
	public List<ScheduleEntryView> schedule(String semesterCode) {
		return schedule(semesterCode, "ALL", null);
	}

	/**
	 * 从服务端执行多维课表过滤。管理端不能依赖前端过滤，否则浏览器仍会收到
	 * 不属于所选教师、学生或班级的完整课表数据。
	 */
	@Transactional(readOnly = true)
	public List<ScheduleEntryView> schedule(
			String semesterCode,
			String dimension,
			String targetId) {
		return schedule(semesterCode, dimension, targetId, null);
	}

	@Transactional(readOnly = true)
	public List<ScheduleEntryView> schedule(
			String semesterCode, String dimension, String targetId, Set<String> campusIds) {
		String normalizedSemester = required(semesterCode, "学期编码");
		String normalizedDimension = dimension == null || dimension.isBlank()
				? "ALL"
				: dimension.trim().toUpperCase();
		if (!Set.of(
				"ALL",
				"TEACHER",
				"TEACHING_CLASS",
				"ADMIN_CLASS",
				"STUDENT",
				"CLASSROOM").contains(normalizedDimension)) {
			throw new IllegalArgumentException("不支持的课表查询维度：" + normalizedDimension);
		}
		if (!"ALL".equals(normalizedDimension)) {
			required(targetId, "查询对象");
		}

		List<ScheduleEntry> semesterEntries = entries
				.findBySemesterCodeOrderByDayOfWeekAscPeriodNoAsc(normalizedSemester);
		Map<String, CourseOffering> offeringById = offerings
				.findBySemesterCodeOrderByOfferingCode(normalizedSemester)
				.stream()
				.collect(Collectors.toMap(CourseOffering::getId, item -> item));
		Set<String> permittedOfferingIds = resolveOfferingIds(
				normalizedDimension,
				targetId,
				offeringById);
		Predicate<ScheduleEntry> filter = switch (normalizedDimension) {
			case "ALL" -> item -> true;
			case "CLASSROOM" -> item -> targetId.equals(item.getClassroomId());
			default -> item -> permittedOfferingIds.contains(item.getOfferingId());
		};
		Map<String, Classroom> classroomById = classrooms.findAllById(
				semesterEntries.stream().map(ScheduleEntry::getClassroomId).filter(java.util.Objects::nonNull).collect(Collectors.toSet()))
				.stream()
				.collect(Collectors.toMap(Classroom::getId, item -> item));

		return semesterEntries.stream()
				.filter(filter)
				.filter(item -> {
					CourseOffering offering = offeringById.get(item.getOfferingId());
					return campusIds == null || (offering != null && campusIds.contains(offering.getCampusId()));
				})
				.filter(item -> !"CANCELLED".equals(item.getStatus()))
				.map(item -> view(item, offeringById, classroomById))
				.toList();
	}

	@Transactional
	public ScheduleEntryView saveEntry(String id, ScheduleEntryCommand command) {
		resourceLock.lockSemester(command.semesterCode());
		validateEntry(command);
		CourseOffering offering = offerings.findById(command.offeringId())
				.orElseThrow(() -> new IllegalArgumentException("教学任务不存在"));
		if (!CourseOffering.isSchedulingOffering(offering.getStatus())) {
			throw new IllegalArgumentException("此教学班未用于走班排课");
		}
		if (!command.semesterCode().trim().equals(offering.getSemesterCode())) {
			throw new IllegalArgumentException("教学任务不属于当前学期");
		}
		String roomId = command.classroomId() == null || command.classroomId().isBlank() ? null : command.classroomId();
		if (roomId == null && (!offering.isTeacherOptional()
				|| offering.getRequiredRoomType() != null && !offering.getRequiredRoomType().isBlank()
				|| offering.getRequiredEquipmentCodes() != null && !offering.getRequiredEquipmentCodes().isBlank())) {
			throw new IllegalArgumentException("请为教学任务选择教室");
		}
		Classroom classroom = roomId == null ? null : classrooms.findById(roomId)
				.orElseThrow(() -> new IllegalArgumentException("教室不存在"));
		if (classroom != null) {
			if (campusMismatch(offering, classroom)) {
				throw new IllegalArgumentException("教学任务和教室必须属于同一校区");
			}
			if (!classroom.allowsScheduling()) {
				throw new IllegalStateException("该场地未启用或未开放排课");
			}
			if (offering.getStudentCount() < 1) {
				throw new IllegalStateException("请先填写教学班人数，再指定教室");
			}
			if (classroom.getCapacity() < offering.getStudentCount()) {
				throw new IllegalStateException("教室容量小于教学班人数");
			}
			if (offering.getRequiredRoomType() != null
					&& !offering.getRequiredRoomType().isBlank()
					&& !offering.getRequiredRoomType().equals(classroom.getRoomType())) {
				throw new IllegalStateException("教室类型不满足教学任务要求");
			}
			if (!containsAllCodes(classroom.getEquipmentCodes(), offering.getRequiredEquipmentCodes())) {
				throw new IllegalStateException("教室设备不满足教学任务要求");
			}
		}
		int duration = command.durationPeriods() == null ? 1 : command.durationPeriods();
		assertActivitySlot(command.semesterCode(), offering, command.dayOfWeek(), command.periodNo(), duration);
		academicCalendar.validateSchedulingSlot(
				command.semesterCode(),
				classroom == null ? offering.getCampusId() : classroom.getCampusId(),
				command.periodNo(),
				duration);
		boolean roomUnavailable = roomId != null && unavailableSlots
				.findBySemesterCodeOrderByClassroomIdAscDayOfWeekAscStartPeriodAsc(command.semesterCode())
				.stream()
				.filter(item -> "ACTIVE".equals(item.getStatus()))
				.filter(item -> roomId.equals(item.getClassroomId()))
				.anyMatch(item -> command.dayOfWeek().equals(item.getDayOfWeek())
						&& command.periodNo() <= item.getEndPeriod()
						&& command.periodNo() + duration - 1 >= item.getStartPeriod());
		if (roomUnavailable) {
			throw new IllegalStateException("教室在所选时段不可用");
		}
		String weekPattern = command.weekPattern() == null ? "ALL" : command.weekPattern();
		boolean teacherForbidden = offering.teachingTeacherIds().stream()
				.flatMap(teacherId -> teacherConstraints
						.findBySemesterCodeAndTeacherId(command.semesterCode(), teacherId).stream())
				.filter(item -> "FORBIDDEN".equals(item.getConstraintType()))
				.anyMatch(item -> item.getDayOfWeek().equals(command.dayOfWeek())
						&& item.getPeriodNo() >= command.periodNo()
						&& item.getPeriodNo() < command.periodNo() + duration);
		if (teacherForbidden) {
			throw new IllegalStateException("排课冲突：命中教师禁排时间");
		}
		List<ScheduleEntry> overlapping = entries.findOverlapping(
				command.semesterCode(),
				command.dayOfWeek(),
				command.periodNo(),
				command.periodNo() + duration - 1,
				command.startWeek(),
				command.endWeek(),
				id);
		Set<String> targetStudentIds = enrolledStudentIds(command.offeringId());
		// 已发布考试反向占用具体日期资源，不能再通过新增周课表绕过发布检查。
		List<String> teacherIds = offering.teachingTeacherIds();
		for (String teacherId : teacherIds.isEmpty() ? java.util.Collections.<String>singletonList(null) : teacherIds) {
			examReservations.assertWeeklyCourseAvailable(
					command.semesterCode(),
					classroom == null ? offering.getCampusId() : classroom.getCampusId(),
					command.dayOfWeek(),
					command.periodNo(),
					duration,
					command.startWeek(),
					command.endWeek(),
					weekPattern,
					command.classroomId(),
					teacherId,
					targetStudentIds);
		}
		for (ScheduleEntry existing : overlapping) {
			if (!weekPatternsOverlap(existing.getWeekPattern(), weekPattern)) {
				continue;
			}
			CourseOffering occupied = offerings.findById(existing.getOfferingId()).orElse(null);
			if (roomId != null && roomId.equals(existing.getClassroomId())) {
				throw new IllegalStateException("排课冲突：该时间段教室已被占用");
			}
			if (existing.getOfferingId().equals(command.offeringId()) || CourseOffering.conflictsWithFixedPeriod(offering, occupied, offerings::findCombinedSourceClassIds)) {
				throw new IllegalStateException("排课冲突：该教学班在相同时间已有课程");
			}
			if (occupied != null && offering.teachingTeacherIds().stream().anyMatch(occupied::includesTeacher)) {
				throw new IllegalStateException("排课冲突：教师在相同时间已有课程");
			}
			if (!targetStudentIds.isEmpty()
					&& teachingClassMembers
							.findByOfferingIdOrderByCreateTime(existing.getOfferingId())
							.stream()
							.anyMatch(member -> "ENROLLED".equals(member.getEnrollmentStatus())
									&& targetStudentIds.contains(member.getStudentId()))) {
				throw new IllegalStateException("排课冲突：学生在相同时间已有课程");
			}
		}
		ScheduleEntry value = id == null
				? new ScheduleEntry()
				: entries.findById(id).orElseThrow(() -> new IllegalArgumentException("课表项不存在"));
		if (id != null
				&& command.recordVersion() != null
				&& !command.recordVersion().equals(value.getRecordVersion())) {
			throw new IllegalStateException("课表已被其他用户修改，请刷新后重试");
		}
		value.setSemesterCode(command.semesterCode().trim());
		value.setOfferingId(command.offeringId());
		value.setClassroomId(roomId);
		value.setDayOfWeek(command.dayOfWeek());
		value.setPeriodNo(command.periodNo());
		value.setDurationPeriods(duration);
		value.setWeekPattern(weekPattern);
		value.setStartWeek(command.startWeek());
		value.setEndWeek(command.endWeek());
		value.setLocked(offering.isTeacherOptional() || Boolean.TRUE.equals(command.locked()));
		return view(entries.save(value));
	}

	@Transactional
	public void deleteEntry(String id) {
		entries.deleteById(id);
	}

	@Transactional(readOnly = true)
	public List<TeacherTimeConstraint> teacherConstraints(String semesterCode) {
		return teacherConstraints.findBySemesterCodeOrderByTeacherIdAscDayOfWeekAscPeriodNoAsc(
				required(semesterCode, "学期编码"));
	}

	@Transactional(readOnly = true)
	public TeacherTimeConstraint teacherConstraint(String id) {
		return teacherConstraints.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("教师时间约束不存在"));
	}

	@Transactional
	public TeacherTimeConstraint saveTeacherConstraint(String id, TeacherTimeConstraint command) {
		if (command.getDayOfWeek() == null || command.getDayOfWeek() < 1 || command.getDayOfWeek() > 7) {
			throw new IllegalArgumentException("星期必须在 1 到 7 之间");
		}
		positive(command.getPeriodNo(), "节次");
		required(command.getSemesterCode(), "学期编码");
		required(command.getTeacherId(), "教师");
		if (!java.util.Set.of("FORBIDDEN", "PREFERRED").contains(command.getConstraintType())) {
			throw new IllegalArgumentException("约束类型必须为 FORBIDDEN 或 PREFERRED");
		}
		command.setId(id);
		TeacherTimeConstraint value = id == null
				? command
				: teacherConstraints.findById(id)
						.map(existing -> {
							command.setId(existing.getId());
							command.setCreateBy(existing.getCreateBy());
							command.setCreateTime(existing.getCreateTime());
							return command;
						})
						.orElseThrow(() -> new IllegalArgumentException("教师时间约束不存在"));
		return teacherConstraints.save(value);
	}

	@Transactional
	public void deleteTeacherConstraint(String id) {
		teacherConstraints.deleteById(id);
	}

	public List<ClassroomUnavailableSlot> unavailableSlots(String semesterCode) {
		return unavailableSlots.findBySemesterCodeOrderByClassroomIdAscDayOfWeekAscStartPeriodAsc(
				required(semesterCode, "学期编码"));
	}

	@Transactional(readOnly = true)
	public ClassroomUnavailableSlot unavailableSlot(String id) {
		return unavailableSlots.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("不可用时段不存在"));
	}

	@Transactional
	public ClassroomUnavailableSlot saveUnavailableSlot(String id, ClassroomUnavailableSlot command) {
		classrooms.findById(command.getClassroomId())
				.orElseThrow(() -> new IllegalArgumentException("教室不存在"));
		if (command.getDayOfWeek() == null || command.getDayOfWeek() < 1 || command.getDayOfWeek() > 7) {
			throw new IllegalArgumentException("星期必须在 1 到 7 之间");
		}
		positive(command.getStartPeriod(), "开始节次");
		positive(command.getEndPeriod(), "结束节次");
		if (command.getStartPeriod() > command.getEndPeriod()) {
			throw new IllegalArgumentException("开始节次不能晚于结束节次");
		}
		ClassroomUnavailableSlot value = id == null
				? new ClassroomUnavailableSlot()
				: unavailableSlots.findById(id)
						.orElseThrow(() -> new IllegalArgumentException("不可用时段不存在"));
		value.setSemesterCode(required(command.getSemesterCode(), "学期编码"));
		value.setClassroomId(command.getClassroomId());
		value.setDayOfWeek(command.getDayOfWeek());
		value.setStartPeriod(command.getStartPeriod());
		value.setEndPeriod(command.getEndPeriod());
		value.setReason(required(command.getReason(), "不可用原因"));
		value.setStatus(command.getStatus() == null ? "ACTIVE" : command.getStatus());
		return unavailableSlots.save(value);
	}

	@Transactional
	public void deleteUnavailableSlot(String id) {
		unavailableSlots.deleteById(id);
	}

	private ScheduleEntryView view(ScheduleEntry entry) {
		CourseOffering offering = offerings.findById(entry.getOfferingId()).orElseThrow();
		Map<String, Classroom> rooms = entry.getClassroomId() == null ? Map.of()
				: Map.of(entry.getClassroomId(), classrooms.findById(entry.getClassroomId()).orElseThrow());
		return view(entry, Map.of(offering.getId(), offering), rooms);
	}

	private ScheduleEntryView view(
			ScheduleEntry entry,
			Map<String, CourseOffering> offeringById,
			Map<String, Classroom> classroomById) {
		CourseOffering offering = offeringById.get(entry.getOfferingId());
		Classroom classroom = entry.getClassroomId() == null ? null : classroomById.get(entry.getClassroomId());
		if (offering == null || entry.getClassroomId() != null && classroom == null) {
			throw new IllegalStateException("课表关联的教学任务或教室不存在");
		}
		return new ScheduleEntryView(
				entry.getId(),
				entry.getSemesterCode(),
				offering.getId(),
				offering.getOfferingCode(),
				offering.getCourseName(),
				offering.getTeachingClassName(),
				offering.displayTeacherNames(),
				entry.getClassroomId(),
				classroom == null ? "" : classroom.getRoomName(),
				entry.getDayOfWeek(),
				entry.getPeriodNo(),
				entry.getDurationPeriods(),
				entry.getWeekPattern(),
				entry.getStartWeek(),
				entry.getEndWeek(),
				entry.getStatus(),
				entry.getLocked(),
				entry.getRecordVersion());
	}

	private Set<String> resolveOfferingIds(
			String dimension,
			String targetId,
			Map<String, CourseOffering> offeringById) {
		return switch (dimension) {
			case "ALL", "CLASSROOM" -> Set.of();
			case "TEACHER" -> offeringById.values().stream()
					.filter(item -> item.includesTeacher(targetId))
					.map(CourseOffering::getId)
					.collect(Collectors.toSet());
			case "TEACHING_CLASS" -> offeringById.containsKey(targetId)
					? Set.of(targetId)
					: Set.of();
			case "STUDENT" -> {
				Set<String> result = teachingClassMembers.findByStudentIdAndEnrollmentStatus(targetId, "ENROLLED")
						.stream().map(member -> member.getOfferingId()).collect(Collectors.toSet());
				students.findById(targetId)
						.filter(student -> "ACTIVE".equals(student.getEnrollmentStatus()))
						.map(student -> student.getAdministrativeClassId())
						.ifPresent(classId -> offeringById.values().stream()
								.filter(CourseOffering::isTeacherOptional)
								.filter(offering -> classId.equals(offering.getAdministrativeClassId()))
								.forEach(offering -> result.add(offering.getId())));
				yield result;
			}
			case "ADMIN_CLASS" -> {
				List<String> studentIds = students.findByAdministrativeClassId(targetId)
						.stream()
						.map(item -> item.getId())
						.toList();
				Set<String> result = offeringById.values().stream()
						.filter(item -> targetId.equals(item.getAdministrativeClassId()))
						.map(CourseOffering::getId).collect(Collectors.toSet());
				if (!studentIds.isEmpty()) {
					teachingClassMembers.findByStudentIdInAndEnrollmentStatus(studentIds, "ENROLLED")
							.forEach(member -> result.add(member.getOfferingId()));
				}
				yield result;
			}
			default -> throw new IllegalArgumentException("不支持的课表维度：" + dimension);
		};
	}

	private boolean campusMismatch(CourseOffering offering, Classroom classroom) {
		return !java.util.Objects.equals(offering.getCampusId(), classroom.getCampusId());
	}

	private Set<String> enrolledStudentIds(String offeringId) {
		return teachingClassMembers.findByOfferingIdOrderByCreateTime(offeringId)
				.stream()
				.filter(member -> "ENROLLED".equals(member.getEnrollmentStatus()))
				.map(member -> member.getStudentId())
				.collect(Collectors.toSet());
	}

	private boolean containsAllCodes(String actual, String requiredCodes) {
		if (requiredCodes == null || requiredCodes.isBlank()) {
			return true;
		}
		Set<String> actualValues = java.util.Arrays.stream(
				actual == null ? new String[0] : actual.split(","))
				.map(String::trim)
				.filter(value -> !value.isBlank())
				.collect(Collectors.toSet());
		return java.util.Arrays.stream(requiredCodes.split(","))
				.map(String::trim)
				.filter(value -> !value.isBlank())
				.allMatch(actualValues::contains);
	}

	private void validateOffering(CourseOffering value) {
		required(value.getSemesterCode(), "学期编码");
		required(value.getOfferingCode(), "教学班编码");
		required(value.getCourseCode(), "课程编码");
		required(value.getCourseName(), "课程名称");
		required(value.getTeachingClassName(), "教学班名称");
		if (value.isTeacherOptional()) {
			required(value.getAdministrativeClassId(), "无需教师课程的来源行政班");
			required(value.getCampusId(), "所属校区");
			if ((value.getTeacherId() != null && !value.getTeacherId().isBlank())
					|| (value.getCoTeacherId() != null && !value.getCoTeacherId().isBlank())) {
				throw new IllegalArgumentException("无需教师课程不能同时指定教师");
			}
		} else {
			required(value.getTeacherId(), "教师");
			required(value.getTeacherName(), "教师姓名");
		}
		// Fixed periods without a room can reserve a class before the student list is available.
		if (!value.isTeacherOptional() || !Integer.valueOf(0).equals(value.getStudentCount())) {
			positive(value.getStudentCount(), "学生人数");
		}
		positive(value.getWeeklyLessons(), "周课时");
		positive(value.getPreferredDurationPeriods() == null ? 1 : value.getPreferredDurationPeriods(), "连堂节数");
		if (value.getWeekPattern() != null
				&& !Set.of("ALL", "ODD", "EVEN").contains(value.getWeekPattern())) {
			throw new IllegalArgumentException("周模式必须为 ALL、ODD 或 EVEN");
		}
		if (value.getAdministrativeClassId() != null
				&& !value.getAdministrativeClassId().isBlank()) {
			var source = administrativeClasses.findById(value.getAdministrativeClassId())
					.orElseThrow(() -> new IllegalArgumentException("来源行政班不存在"));
			if (!"ACTIVE".equals(source.getStatus())
					|| !java.util.Objects.equals(source.getCampusId(), value.getCampusId())) {
				throw new IllegalArgumentException("来源行政班必须为同校区启用班级");
			}
		}
	}

	private void validateEntry(ScheduleEntryCommand value) {
		required(value.semesterCode(), "学期编码");
		required(value.offeringId(), "教学任务");
		if (value.dayOfWeek() == null || value.dayOfWeek() < 1 || value.dayOfWeek() > 7) {
			throw new IllegalArgumentException("星期必须在 1 到 7 之间");
		}
		positive(value.periodNo(), "节次");
		if (value.durationPeriods() != null && value.durationPeriods() <= 0) {
			throw new IllegalArgumentException("连堂节数必须大于 0");
		}
		if (value.weekPattern() != null
				&& !java.util.Set.of("ALL", "ODD", "EVEN").contains(value.weekPattern())) {
			throw new IllegalArgumentException("周模式必须为 ALL、ODD 或 EVEN");
		}
		positive(value.startWeek(), "开始周");
		positive(value.endWeek(), "结束周");
		if (value.startWeek() > value.endWeek()) {
			throw new IllegalArgumentException("开始周不能晚于结束周");
		}
	}

	private boolean weekPatternsOverlap(String left, String right) {
		return "ALL".equals(left) || "ALL".equals(right) || left.equals(right);
	}

	private int positive(Integer value, String name) {
		if (value == null || value <= 0) {
			throw new IllegalArgumentException(name + "必须大于 0");
		}
		return value;
	}

	private String required(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(name + "不能为空");
		}
		return value.trim();
	}

	private Pageable pageable(int page, int size) {
		return PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100));
	}
}
