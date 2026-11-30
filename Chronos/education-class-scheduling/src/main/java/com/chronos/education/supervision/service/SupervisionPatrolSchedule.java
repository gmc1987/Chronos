package com.chronos.education.supervision.service;

import com.chronos.Idao.IEmployeeAssignmentRepository;
import com.chronos.Idao.IOrganizationUnitRepository;
import com.chronos.education.scheduling.dao.AcademicTermRepository;
import com.chronos.education.scheduling.dao.BellPeriodRepository;
import com.chronos.education.scheduling.dao.BellScheduleRepository;
import com.chronos.education.scheduling.dao.ClassroomRepository;
import com.chronos.education.scheduling.dao.CourseOfferingRepository;
import com.chronos.education.scheduling.dao.TeacherAcademicProfileRepository;
import com.chronos.education.scheduling.model.AcademicTerm;
import com.chronos.education.scheduling.model.BellPeriod;
import com.chronos.education.scheduling.model.Classroom;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.education.scheduling.model.EducationDataScope;
import com.chronos.education.scheduling.model.ScheduleOccurrenceView;
import com.chronos.education.scheduling.model.TeacherAcademicProfile;
import com.chronos.education.scheduling.service.EducationDataScopeService;
import com.chronos.education.scheduling.service.ScheduleOccurrenceService;
import com.chronos.education.scheduling.service.SchedulePlanVersionService;
import com.chronos.education.supervision.model.SupervisionPlan;
import com.chronos.model.pojo.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SupervisionPatrolSchedule {
	private final AcademicTermRepository terms;
	private final CourseOfferingRepository offerings;
	private final TeacherAcademicProfileRepository teachers;
	private final ClassroomRepository classrooms;
	private final BellScheduleRepository bells;
	private final BellPeriodRepository periods;
	private final SchedulePlanVersionService versions;
	private final ScheduleOccurrenceService calendar;
	private final EducationDataScopeService scopes;
	private final IEmployeeAssignmentRepository employeeAssignments;
	private final IOrganizationUnitRepository units;

	public record Lesson(String key, String sourceEntryId, String course, String teachingClass, String teacherId,
			String teacherName, String campusId, String classroomId, String location, int period,
			@JsonFormat(shape = JsonFormat.Shape.STRING) LocalDateTime startsAt,
			@JsonFormat(shape = JsonFormat.Shape.STRING) LocalDateTime endsAt, String status, String exceptionId) {
		@JsonProperty("revision")
		public String revision() {
			return UUID.nameUUIDFromBytes(toString().getBytes(StandardCharsets.UTF_8)).toString();
		}
	}

	public record Department(String id, String name) {}
	public record TermOption(String code, String name, LocalDate startDate, LocalDate endDate, boolean current) {}

	public List<TermOption> terms(String schoolId) {
		return terms.findByOrganizationIdOrderByStartDateDesc(schoolId).stream()
				.map(term -> new TermOption(term.getTermCode(), term.getTermName(), term.getStartDate(),
						term.getEndDate(), Boolean.TRUE.equals(term.getCurrentTerm())))
				.toList();
	}

	public AcademicTerm requireTerm(String schoolId, String semesterCode) {
		var term = terms.findByTermCode(semesterCode).orElseThrow(() -> new IllegalArgumentException("学期不存在"));
		if (!schoolId.equals(term.getOrganizationId())) {
			throw new AccessDeniedException("学期不属于督导计划的学校");
		}
		return term;
	}

	public Page<Lesson> page(SupervisionPlan plan, EducationDataScope scope, String code, LocalDate date,
			String keyword, PageRequest page) {
		String term = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
		var matches = lessons(plan, scope, code, date).stream()
				.filter(item -> String.join(" ", item.course(), item.teachingClass(), item.teacherName(), item.location())
						.toLowerCase(Locale.ROOT).contains(term))
				.toList();
		int start = (int) Math.min(matches.size(), page.getOffset());
		int end = Math.min(start + page.getPageSize(), matches.size());
		return new PageImpl<>(matches.subList(start, end), page, matches.size());
	}

	public Lesson requireLesson(SupervisionPlan plan, EducationDataScope scope, String code, LocalDate date,
			String key, String revision) {
		return lessons(plan, scope, code, date).stream()
				.filter(lesson -> lesson.key().equals(key) && lesson.revision().equals(revision))
				.findFirst().orElseThrow(() -> new IllegalStateException("课次已变化或不可巡堂，请重新查询日期课表"));
	}

	private List<Lesson> lessons(SupervisionPlan plan, EducationDataScope scope, String code, LocalDate date) {
		var term = requireTerm(plan.getSchoolId(), code);
		if (date.isBefore(plan.getStartDate()) || date.isAfter(plan.getEndDate())
				|| date.isBefore(term.getStartDate()) || date.isAfter(term.getEndDate())) {
			throw new IllegalArgumentException("请选择督导计划和学期重叠范围内的日期");
		}
		var campuses = scopes.scheduleOrganizationCampuses(scope, plan.getSchoolId());
		var courseMap = offerings.findBySemesterCodeOrderByOfferingCode(code).stream()
				.filter(offering -> campuses.contains(offering.getCampusId()))
				.filter(offering -> plan.getCampusId() == null || plan.getCampusId().equals(offering.getCampusId()))
				.collect(Collectors.toMap(CourseOffering::getId, Function.identity()));
		var published = versions.latestPublishedEntries(code);
		if (published.isEmpty() || courseMap.isEmpty()) return List.of();
		// 让日期课表使用完整发布快照处理调课和补课的源课次，之后再按当前机构和校区筛选。
		var dates = calendar.publishedOccurrences(code, date, published).stream()
				.filter(item -> !Set.of("CANCELLED", "MOVED_OUT").contains(item.occurrenceStatus()))
				.filter(item -> courseMap.containsKey(item.entry().offeringId()))
				.toList();
		var teacherMap = teachers.findSupervisionTeachers(campuses, date).stream()
				.collect(Collectors.toMap(BaseEntity::getId, Function.identity()));
		var roomMap = classrooms.findAllById(dates.stream().map(ScheduleOccurrenceView::effectiveClassroomId)
				.filter(Objects::nonNull).collect(Collectors.toSet())).stream()
				.filter(room -> campuses.contains(room.getCampusId()))
				.collect(Collectors.toMap(BaseEntity::getId, Function.identity()));
		Map<String, Map<Integer, BellPeriod>> timetable = new HashMap<>();
		return dates.stream().map(item -> {
			var offering = courseMap.get(item.entry().offeringId());
			var teacher = teacherMap.get(teacherId(item, offering));
			var room = roomMap.get(item.effectiveClassroomId());
			if (teacher == null || room == null) return null;
			var bellPeriods = timetable.computeIfAbsent(offering.getCampusId(), campus -> periodMap(term.getId(), campus));
			return toLesson(item, offering, teacher, room, bellPeriods);
		}).filter(Objects::nonNull).sorted(Comparator.comparing(Lesson::startsAt).thenComparing(Lesson::key)).toList();
	}

	private Lesson toLesson(ScheduleOccurrenceView item, CourseOffering offering, TeacherAcademicProfile teacher,
			Classroom room, Map<Integer, BellPeriod> timetable) {
		int period = item.effectivePeriodNo();
		int duration = item.entry().durationPeriods() == null ? 1 : Math.max(1, item.entry().durationPeriods());
		var first = timetable.get(period);
		var last = timetable.get(period + duration - 1);
		if (first == null || last == null || !last.getEndTime().isAfter(first.getStartTime())) return null;
		String key = item.occurrenceKey();
		if (Set.of("MOVED_IN", "MAKEUP").contains(item.occurrenceStatus())) key += "@" + item.exceptionId();
		return new Lesson(key, item.entry().id(), item.entry().courseName(), item.entry().teachingClassName(),
				teacher.getId(), teacher.getTeacherName(), offering.getCampusId(), room.getId(), room.getRoomName(),
				period, item.date().atTime(first.getStartTime()), item.date().atTime(last.getEndTime()),
				item.occurrenceStatus(), item.exceptionId());
	}

	private String teacherId(ScheduleOccurrenceView item, CourseOffering offering) {
		return item.substituteTeacherId() == null ? offering.getTeacherId() : item.substituteTeacherId();
	}

	private Map<Integer, BellPeriod> periodMap(String termId, String campusId) {
		return bells.findFirstByAcademicTermIdAndCampusIdAndDefaultScheduleTrueAndStatus(termId, campusId, "ACTIVE")
				.map(schedule -> periods.findByBellScheduleIdOrderByPeriodNo(schedule.getId()).stream()
						.filter(period -> Boolean.TRUE.equals(period.getSchedulable()))
						.collect(Collectors.toMap(BellPeriod::getPeriodNo, Function.identity())))
				.orElseGet(Map::of);
	}

	public Department department(Lesson lesson, Set<String> schoolOrganizations) {
		return teachers.findById(lesson.teacherId()).map(TeacherAcademicProfile::getEmployeeId)
				.flatMap(id -> employeeAssignments.findCurrentPrimaryAssignment(id, lesson.startsAt().toLocalDate()))
				.filter(assignment -> schoolOrganizations.contains(assignment.getOrganizationId()))
				.flatMap(assignment -> units.findById(assignment.getOrganizationUnitId()))
				.filter(unit -> schoolOrganizations.contains(unit.getOrgId()))
				.map(unit -> new Department(unit.getId(), unit.getOrganizationUnitName()))
				.orElseGet(() -> new Department(null, null));
	}
}
