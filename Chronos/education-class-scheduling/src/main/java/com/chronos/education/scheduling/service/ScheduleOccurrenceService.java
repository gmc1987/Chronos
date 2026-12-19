package com.chronos.education.scheduling.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.context.SecurityContextHolder;

import com.chronos.education.scheduling.dao.AcademicCalendarDayRepository;
import com.chronos.education.scheduling.dao.AcademicTermRepository;
import com.chronos.education.scheduling.dao.ClassroomRepository;
import com.chronos.education.scheduling.dao.ClassroomUnavailableSlotRepository;
import com.chronos.education.scheduling.dao.CourseOfferingRepository;
import com.chronos.education.scheduling.dao.ScheduleDateExceptionRepository;
import com.chronos.education.scheduling.dao.ScheduleEntryRepository;
import com.chronos.education.scheduling.dao.TeacherTimeConstraintRepository;
import com.chronos.education.scheduling.dao.TeacherAcademicProfileRepository;
import com.chronos.education.scheduling.dao.TeachingClassMemberRepository;
import com.chronos.education.scheduling.dao.LeaveRequestRecordRepository;
import com.chronos.education.scheduling.model.AcademicTerm;
import com.chronos.education.scheduling.model.AcademicCalendarDay;
import com.chronos.education.scheduling.model.Classroom;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.education.scheduling.model.ScheduleDateException;
import com.chronos.education.scheduling.model.ScheduleEntry;
import com.chronos.education.scheduling.model.ScheduleEntryView;
import com.chronos.education.scheduling.model.ScheduleOccurrenceView;
import com.chronos.education.scheduling.model.PendingMakeupView;
import com.chronos.education.scheduling.model.TeacherLeaveCoverageView;
import com.chronos.education.scheduling.model.LeaveRequestRecord;
import com.chronos.service.iService.IAuditLogService;

/** 将周期课表展开为具体日期课表，并在读取时叠加停课、调课、代课和补课例外。 */
@Service
public class ScheduleOccurrenceService {
	private static final Set<String> TYPES = Set.of("MOVE", "CANCEL", "SUBSTITUTE", "MAKEUP");
	private static final Set<String> TEACHER_LEAVE_TYPES = Set.of("STAFF", "TEACHER");
	private static final Set<String> APPROVED_LEAVE_STATUSES =
			Set.of("APPROVED", "PARTIALLY_CANCELLED");
	private final AcademicTermRepository terms;
	private final AcademicCalendarDayRepository calendarDays;
	private final ScheduleEntryRepository entries;
	private final ScheduleDateExceptionRepository exceptions;
	private final ClassSchedulingService scheduling;
	private final CourseOfferingRepository offerings;
	private final ClassroomRepository classrooms;
	private final ClassroomUnavailableSlotRepository unavailableSlots;
	private final TeacherTimeConstraintRepository teacherConstraints;
	private final TeachingClassMemberRepository teachingClassMembers;
	private final ExamResourceReservationService examReservations;
	private final EducationResourceTransactionLock resourceLock;
	private final LeaveRequestRecordRepository leaveRecords;
	private final TeacherAcademicProfileRepository teacherProfiles;
	private final IAuditLogService audit;
	private final TeachingHoursEvidenceStore teachingHours;

	public ScheduleOccurrenceService(
			AcademicTermRepository terms,
			AcademicCalendarDayRepository calendarDays,
			ScheduleEntryRepository entries,
			ScheduleDateExceptionRepository exceptions,
			ClassSchedulingService scheduling,
			CourseOfferingRepository offerings,
			ClassroomRepository classrooms,
			ClassroomUnavailableSlotRepository unavailableSlots,
			TeacherTimeConstraintRepository teacherConstraints,
			TeachingClassMemberRepository teachingClassMembers,
			ExamResourceReservationService examReservations,
			EducationResourceTransactionLock resourceLock,
			LeaveRequestRecordRepository leaveRecords,
			TeacherAcademicProfileRepository teacherProfiles,
			IAuditLogService audit, TeachingHoursEvidenceStore teachingHours) {
		this.terms = terms;
		this.calendarDays = calendarDays;
		this.entries = entries;
		this.exceptions = exceptions;
		this.scheduling = scheduling;
		this.offerings = offerings;
		this.classrooms = classrooms;
		this.unavailableSlots = unavailableSlots;
		this.teacherConstraints = teacherConstraints;
		this.teachingClassMembers = teachingClassMembers;
		this.examReservations = examReservations;
		this.resourceLock = resourceLock;
		this.leaveRecords = leaveRecords;
		this.teacherProfiles = teacherProfiles;
		this.audit = audit;
		this.teachingHours = teachingHours;
	}

	@Transactional(readOnly = true)
	public List<ScheduleOccurrenceView> occurrences(String semesterCode, LocalDate date) {
		return occurrences(semesterCode, date, scheduling.schedule(semesterCode));
	}

	@Transactional(readOnly = true)
	public List<ScheduleOccurrenceView> publishedOccurrencesBetween(
			String semesterCode, LocalDate first, LocalDate last, List<ScheduleEntry> publishedEntries) {
		List<ScheduleEntryView> schedule = publishedViews(semesterCode, publishedEntries);
		return first.datesUntil(last.plusDays(1))
				.flatMap(date -> occurrences(semesterCode, date, schedule).stream())
				.toList();
	}

	/** 门户传入发布快照，避免管理端尚未发布的草稿出现在个人日期课表中。 */
	@Transactional(readOnly = true)
	public List<ScheduleOccurrenceView> publishedOccurrences(
			String semesterCode,
			LocalDate date,
			List<ScheduleEntry> publishedEntries) {
		return occurrences(semesterCode, date, publishedViews(semesterCode, publishedEntries));
	}

	private List<ScheduleEntryView> publishedViews(String semesterCode, List<ScheduleEntry> publishedEntries) {
		Map<String, CourseOffering> offeringById = offerings
				.findBySemesterCodeOrderByOfferingCode(semesterCode)
				.stream()
				.collect(Collectors.toMap(CourseOffering::getId, item -> item));
		Map<String, Classroom> classroomById = classrooms.findAllById(
				publishedEntries.stream()
						.map(ScheduleEntry::getClassroomId).filter(java.util.Objects::nonNull)
						.collect(Collectors.toSet()))
				.stream()
				.collect(Collectors.toMap(Classroom::getId, item -> item));
		return publishedEntries.stream()
				.filter(item -> !"CANCELLED".equals(item.getStatus()))
				.map(item -> view(
						item,
						offeringById.get(item.getOfferingId()),
						classroomById.get(item.getClassroomId())))
				.toList();
	}

	private List<ScheduleOccurrenceView> occurrences(
			String semesterCode,
			LocalDate date,
			List<ScheduleEntryView> schedule) {
		AcademicTerm term = term(semesterCode);
		if (date.isBefore(term.getStartDate()) || date.isAfter(term.getEndDate())) {
			return List.of();
		}
		AcademicCalendarDay calendarDay = calendarDays
				.findByAcademicTermIdAndCalendarDate(term.getId(), date).orElse(null);
		boolean teachingDate = calendarDay == null
				? date.getDayOfWeek().getValue() <= 5
				: Boolean.TRUE.equals(calendarDay.getTeachingDay());
		if (teachingDate && date.getDayOfWeek().getValue() > 5
				&& (calendarDay == null || calendarDay.getScheduleDate() == null)) {
			throw new IllegalStateException("周末教学日尚未指定参照课表日期：" + date);
		}
		LocalDate scheduleDate = calendarDay == null || calendarDay.getScheduleDate() == null
				? date : calendarDay.getScheduleDate();
		List<ScheduleDateException> active = exceptions
				.findBySemesterCodeAndStatusOrderBySourceDateAsc(semesterCode, "ACTIVE");
		List<ScheduleOccurrenceView> result = new ArrayList<>();
		if (teachingDate) {
			schedule.stream()
					.filter(entry -> scheduledOn(entry, term, scheduleDate))
					.map(entry -> baseOccurrence(entry, date, active))
					.forEach(result::add);
		}
		active.stream()
				.filter(item -> date.equals(item.getTargetDate()))
				.filter(item -> "MOVE".equals(item.getExceptionType())
						|| "MAKEUP".equals(item.getExceptionType()))
				.map(item -> targetOccurrence(item, schedule, date))
				.forEach(result::add);
		return result.stream()
				.sorted(Comparator.comparing(ScheduleOccurrenceView::effectivePeriodNo))
				.toList();
	}

	private ScheduleEntryView view(
			ScheduleEntry entry,
			CourseOffering offering,
			Classroom classroom) {
		return new ScheduleEntryView(
				entry.getId(),
				entry.getSemesterCode(),
				entry.getOfferingId(),
				offering == null ? "" : offering.getOfferingCode(),
				offering == null ? "未知课程" : offering.getCourseName(),
				offering == null ? "" : offering.getTeachingClassName(),
				offering == null ? "" : offering.displayTeacherNames(),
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

	@Transactional(readOnly = true)
	public List<ScheduleDateException> exceptions(
			String semesterCode,
			LocalDate startDate,
			LocalDate endDate) {
		return exceptions.findBySemesterCodeAndSourceDateBetweenAndStatusOrderBySourceDateAsc(
				semesterCode, startDate, endDate, "ACTIVE");
	}

	@Transactional(readOnly = true)
	public List<ScheduleDateException> exceptionHistory(String semesterCode) {
		return exceptions.findBySemesterCodeOrderBySourceDateDesc(semesterCode);
	}

	/** 假期停课只影响具体发生日；未安置的课次在此列出，供教务提前或顺延补课。 */
	@Transactional(readOnly = true)
	public List<PendingMakeupView> pendingMakeups(String semesterCode) {
		return pendingMakeups(semesterCode, scheduling.schedule(semesterCode));
	}

	@Transactional(readOnly = true)
	public List<PendingMakeupView> publishedPendingMakeups(String semesterCode, List<ScheduleEntry> publishedEntries) {
		return pendingMakeups(semesterCode, publishedViews(semesterCode, publishedEntries));
	}

	private List<PendingMakeupView> pendingMakeups(String semesterCode, List<ScheduleEntryView> weekly) {
		AcademicTerm term = term(semesterCode);
		List<AcademicCalendarDay> days = calendarDays
				.findByAcademicTermIdOrderByCalendarDate(term.getId());
		Set<LocalDate> coveredDates = days.stream()
				.filter(day -> Boolean.TRUE.equals(day.getTeachingDay()))
				.map(day -> day.getScheduleDate())
				.filter(date -> date != null)
				.collect(Collectors.toSet());
		List<ScheduleDateException> active =
				exceptions.findBySemesterCodeAndStatusOrderBySourceDateAsc(semesterCode, "ACTIVE");
		Set<String> settledCourses = active.stream()
				.filter(item -> "MAKEUP".equals(item.getExceptionType())
						|| "CANCEL".equals(item.getExceptionType()))
				.map(item -> item.getSourceEntryId() + "@" + item.getSourceDate())
				.collect(Collectors.toSet());
		var holidayMakeups = days.stream()
				.filter(day -> !Boolean.TRUE.equals(day.getTeachingDay()))
				.filter(day -> !coveredDates.contains(day.getCalendarDate()))
				.flatMap(day -> weekly.stream()
						.filter(entry -> scheduledOn(entry, term, day.getCalendarDate()))
						.filter(entry -> !settledCourses.contains(
								entry.id() + "@" + day.getCalendarDate()))
						.map(entry -> new PendingMakeupView(day.getCalendarDate(), entry)))
				.toList();
		Set<String> arranged = active.stream().filter(item -> "MAKEUP".equals(item.getExceptionType()))
				.map(item -> item.getSourceEntryId() + "@" + item.getSourceDate()).collect(Collectors.toSet());
		Map<String, ScheduleEntryView> entriesById = weekly.stream()
				.collect(Collectors.toMap(ScheduleEntryView::id, item -> item));
		List<PendingMakeupView> pending = new ArrayList<>(holidayMakeups);
		for (ScheduleDateException item : active) {
			ScheduleEntryView entry = entriesById.get(item.getSourceEntryId());
			if (item.isMakeupRequired() && entry != null
					&& !arranged.contains(entry.id() + "@" + item.getSourceDate())) {
				pending.add(new PendingMakeupView(item.getSourceDate(), entry, item.getId()));
			}
		}
		return pending.stream().sorted(Comparator.comparing(PendingMakeupView::sourceDate)).toList();
	}

	/** 请假审批只生成待处理课次；教务指定代课教师时仍走日期例外和硬冲突校验。 */
	@Transactional(readOnly = true)
	public List<TeacherLeaveCoverageView> pendingTeacherLeaveCoverage(String semesterCode) {
		AcademicTerm term = term(semesterCode);
		Map<String, String> teacherByOffering = offerings
				.findBySemesterCodeOrderByOfferingCode(semesterCode)
				.stream()
				.collect(Collectors.toMap(CourseOffering::getId, offering -> java.util.Objects.toString(offering.getTeacherId(), "")));
		return leaveRecords.findByStartDateLessThanEqualAndEndDateGreaterThanEqual(
				term.getEndDate(), term.getStartDate()).stream()
				.filter(leave -> TEACHER_LEAVE_TYPES.contains(leave.getApplicantType()))
				.filter(this::isEffectiveApprovedLeave)
				.flatMap(leave -> {
					Set<String> teacherIds = teacherIdsForLeave(leave);
					if (teacherIds.isEmpty()) return java.util.stream.Stream.empty();
					LocalDate first = leave.getStartDate().isBefore(term.getStartDate())
							? term.getStartDate() : leave.getStartDate();
					LocalDate effectiveEnd = effectiveLeaveEnd(leave);
					LocalDate last = effectiveEnd.isAfter(term.getEndDate())
							? term.getEndDate() : effectiveEnd;
					if (last.isBefore(first)) return java.util.stream.Stream.empty();
					return first.datesUntil(last.plusDays(1))
							.flatMap(date -> leaveCoverageOn(
									date, leave.getId(), teacherIds,
									semesterCode, teacherByOffering));
				})
				.sorted(Comparator.comparing(TeacherLeaveCoverageView::date)
						.thenComparing(item -> item.occurrence().effectivePeriodNo()))
				.toList();
	}

	private java.util.stream.Stream<TeacherLeaveCoverageView> leaveCoverageOn(
			LocalDate date,
			String leaveId,
			Set<String> teacherIds,
			String semesterCode,
			Map<String, String> teacherByOffering) {
		return occurrences(semesterCode, date).stream()
				.filter(item -> teacherIds.contains(teacherByOffering.get(item.entry().offeringId())))
				.filter(item -> !Set.of("CANCELLED", "MOVED_OUT", "SUBSTITUTED")
						.contains(item.occurrenceStatus()))
				.map(item -> new TeacherLeaveCoverageView(
						leaveId, teacherByOffering.get(item.entry().offeringId()), date, item));
	}

	/** 新请假台账用员工 ID，旧教师台账用教师档案 ID；教学任务可能使用其中任一种。 */
	private Set<String> teacherIdsForLeave(LeaveRequestRecord leave) {
		if ("STAFF".equals(leave.getApplicantType())) {
			return teacherProfiles.findByEmployeeId(leave.getApplicantId())
					.map(profile -> Set.of(profile.getId(), leave.getApplicantId()))
					.orElse(Set.of());
		}
		if ("TEACHER".equals(leave.getApplicantType())) {
			return teacherProfiles.findById(leave.getApplicantId())
					.map(profile -> Set.of(profile.getId(), profile.getEmployeeId()))
					.orElse(Set.of(leave.getApplicantId()));
		}
		return Set.of();
	}

	private boolean isEffectiveApprovedLeave(LeaveRequestRecord leave) {
		return APPROVED_LEAVE_STATUSES.contains(leave.getStatus());
	}

	private LocalDate effectiveLeaveEnd(LeaveRequestRecord leave) {
		return "APPROVED".equals(leave.getCancellationStatus())
				&& leave.getActualEndDate() != null ? leave.getActualEndDate() : leave.getEndDate();
	}

	private boolean teacherOnApprovedLeave(String teacherId, LocalDate date) {
		return leaveRecords.findByStartDateLessThanEqualAndEndDateGreaterThanEqual(date, date)
				.stream()
				.filter(leave -> TEACHER_LEAVE_TYPES.contains(leave.getApplicantType()))
				.filter(this::isEffectiveApprovedLeave)
				.filter(leave -> !effectiveLeaveEnd(leave).isBefore(date))
				.anyMatch(leave -> teacherIdsForLeave(leave).contains(teacherId));
	}

	@Transactional
	public ScheduleDateException saveException(String id, ScheduleDateException command) {
		AcademicTerm term = term(command.getSemesterCode());
		ScheduleEntry source = entries.findById(command.getSourceEntryId())
				.orElseThrow(() -> new IllegalArgumentException("源课表项不存在"));
		if (!command.getSemesterCode().equals(source.getSemesterCode())) {
			throw new IllegalArgumentException("源课表项不属于当前学期");
		}
		if (!TYPES.contains(command.getExceptionType())) {
			throw new IllegalArgumentException("不支持的课表例外类型");
		}
		resourceLock.lockSemester(source.getSemesterCode());
		assertTermDate(term, command.getSourceDate(), "原上课日期");
		guardConfirmedLesson(command);
		if (id != null) guardConfirmedLesson(exception(id));
		List<ScheduleDateException> sameSource = exceptions
				.findBySemesterCodeAndStatusOrderBySourceDateAsc(command.getSemesterCode(), "ACTIVE").stream()
				.filter(item -> id == null || !id.equals(item.getId()))
				.filter(item -> command.getSourceEntryId().equals(item.getSourceEntryId())
						&& command.getSourceDate().equals(item.getSourceDate()))
				.toList();
		boolean duplicateActive = sameSource.stream().anyMatch(item -> !canCoexist(item, command));
		if (duplicateActive) {
			throw new IllegalStateException("该课程日期已有生效中的调整，请先撤销或编辑原记录");
		}
		AcademicCalendarDay sourceDay = calendarDays
				.findByAcademicTermIdAndCalendarDate(term.getId(), command.getSourceDate())
				.orElse(null);
		if (sourceDay != null && !Boolean.TRUE.equals(sourceDay.getTeachingDay())
				&& !Set.of("MAKEUP", "CANCEL").contains(command.getExceptionType())) {
			throw new IllegalArgumentException("原上课日期不是教学日");
		}
		if ("MAKEUP".equals(command.getExceptionType())
				&& calendarDays.findByAcademicTermIdOrderByCalendarDate(term.getId()).stream()
						.anyMatch(day -> Boolean.TRUE.equals(day.getTeachingDay())
								&& command.getSourceDate().equals(day.getScheduleDate()))) {
			throw new IllegalStateException("原课次已由补班日承接，不能重复补课");
		}
		LocalDate sourceScheduleDate = sourceDay == null || sourceDay.getScheduleDate() == null
				? command.getSourceDate() : sourceDay.getScheduleDate();
		if (!scheduledOn(source, term, sourceScheduleDate)) {
			throw new IllegalArgumentException("原上课日期与周期课表不匹配");
		}
		if ("MOVE".equals(command.getExceptionType()) || "MAKEUP".equals(command.getExceptionType())) {
			assertTermDate(term, command.getTargetDate(), "目标日期");
			if (command.getTargetPeriodNo() == null || command.getTargetPeriodNo() < 1) {
				throw new IllegalArgumentException("目标节次不能为空");
			}
		}
		if ("SUBSTITUTE".equals(command.getExceptionType())
				&& (command.getSubstituteTeacherId() == null
						|| command.getSubstituteTeacherId().isBlank())) {
			throw new IllegalArgumentException("代课教师不能为空");
		}
		assertLeaveLink(command, source);
		validateConflict(command, source, term);
		ScheduleDateException value = id == null
				? new ScheduleDateException()
				: exceptions.findById(id)
						.orElseThrow(() -> new IllegalArgumentException("课表日期例外不存在"));
		value.setSemesterCode(command.getSemesterCode());
		value.setSourceEntryId(command.getSourceEntryId());
		value.setSourceDate(command.getSourceDate());
		value.setExceptionType(command.getExceptionType());
		value.setTargetDate(command.getTargetDate());
		value.setTargetPeriodNo(command.getTargetPeriodNo());
		value.setTargetClassroomId(command.getTargetClassroomId());
		value.setSubstituteTeacherId(command.getSubstituteTeacherId());
		value.setLeaveRecordId(command.getLeaveRecordId());
		value.setWorkflowInstanceId(command.getWorkflowInstanceId());
		value.setReason(required(command.getReason(), "变更原因不能为空"));
		value.setMakeupRequired(command.isMakeupRequired() && "CANCEL".equals(command.getExceptionType()));
		value.setMakeupSourceSuspensionId(sameSource.stream().filter(item -> canCoexist(item, command))
				.map(ScheduleDateException::getId).findFirst().orElse(null));
		value.setStatus("ACTIVE");
		return exceptions.save(value);
	}

	private boolean canCoexist(ScheduleDateException first, ScheduleDateException second) {
		return first.isMakeupRequired() && "MAKEUP".equals(second.getExceptionType());
	}

	private void assertLeaveLink(ScheduleDateException command, ScheduleEntry source) {
		if (command.getLeaveRecordId() != null && !command.getLeaveRecordId().isBlank()) {
			if (!"SUBSTITUTE".equals(command.getExceptionType())) {
				throw new IllegalArgumentException("请假关联只能用于代课调整");
			}
			LeaveRequestRecord leave = leaveRecords.findById(command.getLeaveRecordId())
					.orElseThrow(() -> new IllegalArgumentException("关联请假记录不存在"));
			if (!isEffectiveApprovedLeave(leave)
					|| command.getSourceDate().isBefore(leave.getStartDate())
					|| command.getSourceDate().isAfter(effectiveLeaveEnd(leave))) {
				throw new IllegalStateException("关联请假未覆盖代课日期");
			}
			CourseOffering sourceOffering = offerings.findById(source.getOfferingId())
					.orElseThrow(() -> new IllegalArgumentException("源教学任务不存在"));
			if (!teacherIdsForLeave(leave).contains(sourceOffering.getTeacherId())) {
				throw new IllegalArgumentException("关联请假人与原任课教师不一致");
			}
		}
	}

	@Transactional
	public void cancelException(String id) {
		ScheduleDateException value = exceptions.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("课表日期例外不存在"));
		resourceLock.lockSemester(value.getSemesterCode());
		guardConfirmedLesson(value);
		if (value.isMakeupRequired() && exceptions
				.findBySemesterCodeAndStatusOrderBySourceDateAsc(value.getSemesterCode(), "ACTIVE").stream()
				.anyMatch(item -> "MAKEUP".equals(item.getExceptionType())
						&& value.getSourceEntryId().equals(item.getSourceEntryId())
						&& value.getSourceDate().equals(item.getSourceDate()))) {
			throw new IllegalStateException("请先撤销已安排的补课，再撤销停课");
		}
		value.setStatus("CANCELLED");
		exceptions.save(value);
		auditSuspension(value, "EDU_TEACHING_SUSPENSION_REVOKE");
	}

	@Transactional
	public ScheduleDateException restoreException(String id) {
		ScheduleDateException value = exception(id);
		resourceLock.lockSemester(value.getSemesterCode());
		guardConfirmedLesson(value);
		ScheduleEntry source = entries.findById(value.getSourceEntryId())
				.orElseThrow(() -> new IllegalArgumentException("源课表项不存在"));
		boolean duplicateActive = exceptions
				.findBySemesterCodeAndStatusOrderBySourceDateAsc(value.getSemesterCode(), "ACTIVE")
				.stream()
				.filter(item -> !canCoexist(item, value))
				.anyMatch(item -> value.getSourceEntryId().equals(item.getSourceEntryId())
						&& value.getSourceDate().equals(item.getSourceDate()));
		if (duplicateActive) {
			throw new IllegalStateException("该课程日期已有其他生效调整，不能恢复");
		}
		if (value.getMakeupSourceSuspensionId() != null) {
			ScheduleDateException suspension = exception(value.getMakeupSourceSuspensionId());
			if (!"ACTIVE".equals(suspension.getStatus()) || !suspension.isMakeupRequired()) {
				throw new IllegalStateException("原停课记录已撤销或确认不补，不能恢复补课");
			}
		}
		assertLeaveLink(value, source);
		validateConflict(value, source, term(value.getSemesterCode()));
		value.setStatus("ACTIVE");
		ScheduleDateException saved = exceptions.save(value);
		auditSuspension(saved, "EDU_TEACHING_SUSPENSION_RESTORE");
		return saved;
	}

	@Transactional(readOnly = true)
	public ScheduleDateException exception(String id) {
		return exceptions.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("课表日期例外不存在"));
	}

	@Transactional
	public void waiveSuspensionMakeup(String id) {
		ScheduleDateException value = exception(id);
		resourceLock.lockSemester(value.getSemesterCode());
		if (!"ACTIVE".equals(value.getStatus()) || !value.isMakeupRequired()
				|| exceptions.findBySemesterCodeAndStatusOrderBySourceDateAsc(value.getSemesterCode(), "ACTIVE")
						.stream().anyMatch(item -> "MAKEUP".equals(item.getExceptionType())
								&& value.getSourceEntryId().equals(item.getSourceEntryId())
								&& value.getSourceDate().equals(item.getSourceDate()))) {
			throw new IllegalStateException("当前课次没有可取消的待补课事项");
		}
		auditSuspension(value, "EDU_TEACHING_SUSPENSION_WAIVE_MAKEUP");
		value.setMakeupRequired(false);
		exceptions.save(value);
	}

	private void guardConfirmedLesson(ScheduleDateException change) {
		// 日期变更和授课确认共用学期锁，保留已入账的实际授课记录。
		if (teachingHours.hasConfirmation(change.getSemesterCode(), change.getSourceEntryId(), change.getSourceDate())
				|| teachingHours.hasConfirmation(change.getSemesterCode(), change.getSourceEntryId(), change.getTargetDate())) {
			throw new IllegalStateException("该课次已有授课确认，请先在教师课时台账作废确认");
		}
	}

	private void auditSuspension(ScheduleDateException value, String action) {
		if (!value.isMakeupRequired() && value.getMakeupSourceSuspensionId() == null) return;
		var authentication = SecurityContextHolder.getContext().getAuthentication();
		audit.log(authentication == null ? "SYSTEM" : authentication.getName(), action,
				"exceptionId=" + value.getId() + ",semester=" + value.getSemesterCode()
				+ ",sourceDate=" + value.getSourceDate());
	}

	private ScheduleOccurrenceView baseOccurrence(
			ScheduleEntryView entry,
			LocalDate date,
			List<ScheduleDateException> values) {
		ScheduleDateException exception = values.stream()
				.filter(item -> entry.id().equals(item.getSourceEntryId()) && date.equals(item.getSourceDate()))
				.filter(item -> !"MAKEUP".equals(item.getExceptionType()))
				.findFirst()
				.orElse(null);
		String status = exception == null ? "SCHEDULED" : switch (exception.getExceptionType()) {
			case "CANCEL" -> "CANCELLED";
			case "MOVE" -> "MOVED_OUT";
			case "SUBSTITUTE" -> "SUBSTITUTED";
			default -> "SCHEDULED";
		};
		return occurrence(entry, date, exception, status, entry.periodNo(), entry.classroomId());
	}

	private ScheduleOccurrenceView targetOccurrence(
			ScheduleDateException exception,
			List<ScheduleEntryView> schedule,
			LocalDate date) {
		ScheduleEntryView entry = schedule.stream()
				.filter(item -> item.id().equals(exception.getSourceEntryId()))
				.findFirst()
				.orElseThrow(() -> new IllegalStateException("课表例外关联的源课表不存在"));
		return occurrence(
				entry,
				date,
				exception,
				"MOVE".equals(exception.getExceptionType()) ? "MOVED_IN" : "MAKEUP",
				exception.getTargetPeriodNo(),
				exception.getTargetClassroomId() == null
						? entry.classroomId()
						: exception.getTargetClassroomId());
	}

	private ScheduleOccurrenceView occurrence(
			ScheduleEntryView entry,
			LocalDate date,
			ScheduleDateException exception,
			String status,
			Integer periodNo,
			String classroomId) {
		return new ScheduleOccurrenceView(
				entry.id() + "@" + date,
				date,
				entry,
				status,
				exception == null ? null : exception.getExceptionType(),
				exception == null ? null : exception.getId(),
				exception == null ? null : exception.getReason(),
				periodNo,
				classroomId,
				exception == null ? null : exception.getSubstituteTeacherId());
	}

	/** 对日期级调整执行教室、教师和学生硬冲突校验。 */
	private void validateConflict(
			ScheduleDateException command,
			ScheduleEntry source,
			AcademicTerm term) {
		resourceLock.lockSemester(source.getSemesterCode());
		if ("CANCEL".equals(command.getExceptionType())) {
			return;
		}
		CourseOffering sourceOffering = offerings.findById(source.getOfferingId())
				.orElseThrow(() -> new IllegalArgumentException("教学任务不存在"));
		LocalDate date = command.getTargetDate() == null
				? command.getSourceDate()
				: command.getTargetDate();
		int period = command.getTargetPeriodNo() == null
				? source.getPeriodNo()
				: command.getTargetPeriodNo();
		int duration = Math.max(source.getDurationPeriods() == null ? 1 : source.getDurationPeriods(), 1);
		int scheduleDay = calendarDays.findByAcademicTermIdAndCalendarDate(term.getId(), date)
				.map(day -> day.getScheduleDate()).map(value -> value.getDayOfWeek().getValue()).orElse(date.getDayOfWeek().getValue());
		scheduling.assertActivitySlot(source.getSemesterCode(), sourceOffering, scheduleDay, period, duration);
		String classroomId = command.getTargetClassroomId() == null
				? source.getClassroomId()
				: command.getTargetClassroomId();
		String substituteId = "SUBSTITUTE".equals(command.getExceptionType()) ? command.getSubstituteTeacherId() : null;
		List<String> teacherIds = sourceOffering.teachingTeacherIds(substituteId);
		if ("SUBSTITUTE".equals(command.getExceptionType())
				&& (sourceOffering.isTeacherOptional() || sourceOffering.includesTeacher(substituteId))) {
			throw new IllegalArgumentException("代课教师不能是原任课教师");
		}
		if (teacherIds.stream().anyMatch(id -> teacherOnApprovedLeave(id, date))) {
			throw new IllegalStateException("目标教师在所选日期已批准请假");
		}

		boolean teachingDate = calendarDays.findByAcademicTermIdAndCalendarDate(term.getId(), date)
				.map(day -> Boolean.TRUE.equals(day.getTeachingDay()))
				.orElse(date.getDayOfWeek().getValue() <= 5);
		if (!teachingDate) {
			throw new IllegalStateException("目标日期不是教学日");
		}
		Classroom classroom = classroomId == null ? null : classrooms.findById(classroomId)
				.orElseThrow(() -> new IllegalArgumentException("目标教室不存在"));
		if (classroom != null) {
			if (!classroom.allowsScheduling()) {
				throw new IllegalStateException("目标教室已停用");
			}
			if (classroom.getCapacity() < sourceOffering.getStudentCount()) {
				throw new IllegalStateException("目标教室容量小于教学班人数");
			}
		}
		int weekday = date.getDayOfWeek().getValue();
		boolean unavailable = classroomId != null && unavailableSlots
				.findBySemesterCodeOrderByClassroomIdAscDayOfWeekAscStartPeriodAsc(source.getSemesterCode())
				.stream()
				.filter(slot -> "ACTIVE".equals(slot.getStatus()))
				.filter(slot -> classroomId.equals(slot.getClassroomId()))
				.anyMatch(slot -> weekday == slot.getDayOfWeek()
						&& overlaps(
								period,
								duration,
								slot.getStartPeriod(),
								slot.getEndPeriod() - slot.getStartPeriod() + 1));
		if (unavailable) {
			throw new IllegalStateException("目标教室在所选时段不可用");
		}
		boolean forbidden = teacherIds.stream()
				.flatMap(id -> teacherConstraints.findBySemesterCodeAndTeacherId(source.getSemesterCode(), id).stream())
				.filter(rule -> "FORBIDDEN".equals(rule.getConstraintType()))
				.anyMatch(rule -> weekday == rule.getDayOfWeek()
						&& overlaps(period, duration, rule.getPeriodNo(), 1));
		if (forbidden) {
			throw new IllegalStateException("目标时段命中教师禁排时间");
		}

		Set<String> sourceStudents = studentIds(source.getOfferingId());
		// 调课、补课和代课不能占用已发布考试的考场、监考教师或考生。
		for (String teacherId : teacherIds.isEmpty() ? java.util.Collections.<String>singletonList(null) : teacherIds) {
			examReservations.assertDatedCourseAvailable(
					source.getSemesterCode(),
					sourceOffering.getCampusId(),
					date,
					period,
					duration,
					classroomId,
					teacherId,
					sourceStudents);
		}
		for (ScheduleOccurrenceView occupied : occurrences(source.getSemesterCode(), date)) {
			if (occupied.entry().id().equals(source.getId())
					&& date.equals(command.getSourceDate())) {
				continue;
			}
			if (Set.of("CANCELLED", "MOVED_OUT").contains(occupied.occurrenceStatus())
					|| !overlaps(
							period,
							duration,
							occupied.effectivePeriodNo(),
							occupied.entry().durationPeriods())) {
				continue;
			}
			CourseOffering occupiedOffering = offerings
					.findById(occupied.entry().offeringId())
					.orElse(null);
			List<String> occupiedTeachers = occupiedOffering == null ? List.of()
					: occupiedOffering.teachingTeacherIds(occupied.substituteTeacherId());
			if (classroomId != null && classroomId.equals(occupied.effectiveClassroomId())) {
				throw new IllegalStateException("目标时段教室已被占用");
			}
			if (CourseOffering.conflictsWithFixedPeriod(sourceOffering, occupiedOffering, offerings::findCombinedSourceClassIds)) {
				throw new IllegalStateException("目标时段行政班已有课程");
			}
			if (teacherIds.stream().anyMatch(occupiedTeachers::contains)) {
				throw new IllegalStateException("目标时段教师已有课程");
			}
			Set<String> occupiedStudents = studentIds(occupied.entry().offeringId());
			if (sourceStudents.stream().anyMatch(occupiedStudents::contains)) {
				throw new IllegalStateException("目标时段存在学生个人课表冲突");
			}
		}
	}

	private Set<String> studentIds(String offeringId) {
		return teachingClassMembers.findByOfferingIdOrderByCreateTime(offeringId)
				.stream()
				.filter(member -> "ENROLLED".equals(member.getEnrollmentStatus()))
				.map(member -> member.getStudentId())
				.collect(Collectors.toCollection(HashSet::new));
	}

	private boolean overlaps(int start, int duration, int otherStart, int otherDuration) {
		return start <= otherStart + Math.max(otherDuration, 1) - 1
				&& start + Math.max(duration, 1) - 1 >= otherStart;
	}

	private boolean scheduledOn(ScheduleEntryView entry, AcademicTerm term, LocalDate date) {
		int week = week(term, date);
		return entry.dayOfWeek() == date.getDayOfWeek().getValue()
				&& week >= entry.startWeek()
				&& week <= entry.endWeek()
				&& weekMatches(entry.weekPattern(), week);
	}

	private boolean scheduledOn(ScheduleEntry entry, AcademicTerm term, LocalDate date) {
		int week = week(term, date);
		return entry.getDayOfWeek() == date.getDayOfWeek().getValue()
				&& week >= entry.getStartWeek()
				&& week <= entry.getEndWeek()
				&& weekMatches(entry.getWeekPattern(), week);
	}

	private boolean weekMatches(String pattern, int week) {
		return "ALL".equals(pattern)
				|| ("ODD".equals(pattern) && week % 2 == 1)
				|| ("EVEN".equals(pattern) && week % 2 == 0);
	}

	private int week(AcademicTerm term, LocalDate date) {
		return (int) (ChronoUnit.DAYS.between(term.getStartDate(), date) / 7) + 1;
	}

	private AcademicTerm term(String code) {
		return terms.findByTermCode(code)
				.orElseThrow(() -> new IllegalArgumentException("学期不存在"));
	}

	private void assertTermDate(AcademicTerm term, LocalDate date, String label) {
		if (date == null || date.isBefore(term.getStartDate()) || date.isAfter(term.getEndDate())) {
			throw new IllegalArgumentException(label + "必须位于学期范围内");
		}
	}

	private String required(String value, String message) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(message);
		}
		return value.trim();
	}
}
