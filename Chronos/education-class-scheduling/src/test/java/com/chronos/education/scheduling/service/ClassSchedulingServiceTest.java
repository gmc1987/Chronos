package com.chronos.education.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.chronos.education.scheduling.dao.AdministrativeClassRepository;
import com.chronos.education.scheduling.dao.ClassroomRepository;
import com.chronos.education.scheduling.dao.ClassroomUnavailableSlotRepository;
import com.chronos.education.scheduling.dao.CourseOfferingRepository;
import com.chronos.education.scheduling.dao.ScheduleEntryRepository;
import com.chronos.education.scheduling.dao.StudentProfileRepository;
import com.chronos.education.scheduling.dao.TeacherTimeConstraintRepository;
import com.chronos.education.scheduling.dao.TeachingClassMemberRepository;
import com.chronos.education.scheduling.model.AdministrativeClass;
import com.chronos.education.scheduling.model.Classroom;
import com.chronos.education.scheduling.model.CourseCatalog;
import com.chronos.education.scheduling.model.FixedClassPeriodCommand;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.education.scheduling.model.ScheduleEntryCommand;
import com.chronos.education.scheduling.model.ScheduleEntry;
import com.chronos.education.scheduling.model.TeachingClassMember;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ClassSchedulingServiceTest {
	private CourseOfferingRepository offerings;
	private AdministrativeClassRepository administrativeClasses;
	private ClassroomRepository classrooms;
	private ScheduleEntryRepository entries;
	private TeachingClassMemberRepository members;
	private ClassSchedulingService service;

	@BeforeEach
	void setUp() {
		offerings = mock(CourseOfferingRepository.class);
		administrativeClasses = mock(AdministrativeClassRepository.class);
		classrooms = mock(ClassroomRepository.class);
		entries = mock(ScheduleEntryRepository.class);
		members = mock(TeachingClassMemberRepository.class);
		SchedulePolicyService policies = mock(SchedulePolicyService.class);
		when(policies.resolve(anyString())).thenReturn(new com.chronos.education.scheduling.model.SchedulePolicy());
		service = new ClassSchedulingService(
				offerings,
				administrativeClasses,
				classrooms,
				mock(ClassroomUnavailableSlotRepository.class),
				entries,
				mock(TeacherTimeConstraintRepository.class),
				members,
				mock(StudentProfileRepository.class),
				mock(AcademicCalendarService.class),
				mock(ExamResourceReservationService.class),
				mock(EducationResourceTransactionLock.class),
				mock(SchedulePlanVersionService.class), policies,
				mock(com.chronos.education.scheduling.dao.CourseCatalogRepository.class));
	}

	@Test
	void filtersWeeklyScheduleByOfferingCampusEvenWhenSemesterIsShared() {
		CourseOffering schoolA = new CourseOffering();
		schoolA.setId("offering-a");
		schoolA.setCampusId("school-a");
		CourseOffering schoolB = new CourseOffering();
		schoolB.setId("offering-b");
		schoolB.setCampusId("school-b");
		ScheduleEntry entryA = new ScheduleEntry();
		entryA.setOfferingId(schoolA.getId());
		entryA.setClassroomId("room-a");
		ScheduleEntry entryB = new ScheduleEntry();
		entryB.setOfferingId(schoolB.getId());
		entryB.setClassroomId("room-b");
		Classroom room = new Classroom();
		room.setId("room-a");
		when(classrooms.findAllById(java.util.Set.of("room-a", "room-b"))).thenReturn(List.of(room));
		when(offerings.findBySemesterCodeOrderByOfferingCode("2026-FALL")).thenReturn(List.of(schoolA, schoolB));
		when(entries.findBySemesterCodeOrderByDayOfWeekAscPeriodNoAsc("2026-FALL")).thenReturn(List.of(entryA, entryB));

		org.assertj.core.api.Assertions.assertThat(service.schedule("2026-FALL", "ALL", null, java.util.Set.of("school-a")))
				.extracting(com.chronos.education.scheduling.model.ScheduleEntryView::offeringId)
				.containsExactly("offering-a");
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void rejectsOverlappingClassesWithSharedStudentOrCoTeacher(boolean sharedCoTeacher) {
		CourseOffering target = new CourseOffering();
		target.setId("combined-offering");
		target.setSemesterCode("2026-FALL");
		target.setTeacherId("teacher-a");
		target.setStudentCount(2);
		CourseOffering occupied = new CourseOffering();
		occupied.setId("other-offering");
		occupied.setTeacherId("teacher-b");
		if (sharedCoTeacher) {
			target.setCoTeacherId(occupied.getTeacherId());
		}
		Classroom room = new Classroom();
		room.setId("room-a");
		room.setCapacity(50);
		room.setEnabled(true);
		room.setSchedulingEnabled(true);
		ScheduleEntry existing = new ScheduleEntry();
		existing.setOfferingId(occupied.getId());
		existing.setClassroomId("room-b");
		existing.setWeekPattern("ALL");
		TeachingClassMember targetMember = member(target.getId(), "student-a");
		TeachingClassMember otherMember = member(occupied.getId(), "student-a");
		when(offerings.findById(target.getId())).thenReturn(Optional.of(target));
		when(offerings.findById(occupied.getId())).thenReturn(Optional.of(occupied));
		when(classrooms.findById(room.getId())).thenReturn(Optional.of(room));
		when(entries.findOverlapping(
				"2026-FALL", 1, 1, 1, 1, 20, null))
				.thenReturn(List.of(existing));
		when(members.findByOfferingIdOrderByCreateTime(target.getId()))
				.thenReturn(List.of(targetMember));
		when(members.findByOfferingIdOrderByCreateTime(occupied.getId()))
				.thenReturn(List.of(otherMember));

		ScheduleEntryCommand command = new ScheduleEntryCommand(
				"2026-FALL", target.getId(), room.getId(),
				1, 1, 1, "ALL", 1, 20, false, null);
		assertThatThrownBy(() -> service.saveEntry(null, command))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(sharedCoTeacher ? "教师在相同时间已有课程" : "学生在相同时间已有课程");
	}

	@Test
	void savesTeacherlessAndRoomlessFixedPeriodsAsLockedAndShowsThemOnClassSchedule() {
		CourseOffering fixed = fixedOffering();
		when(offerings.findById(fixed.getId())).thenReturn(Optional.of(fixed));
		when(entries.save(any(ScheduleEntry.class))).thenAnswer(invocation -> {
			ScheduleEntry saved = invocation.getArgument(0);
			when(entries.findBySemesterCodeOrderByDayOfWeekAscPeriodNoAsc("2026-FALL")).thenReturn(List.of(saved));
			return saved;
		});
		when(offerings.findBySemesterCodeOrderByOfferingCode("2026-FALL")).thenReturn(List.of(fixed));
		var command = new ScheduleEntryCommand("2026-FALL", fixed.getId(), null, 1, 5, 1, "ALL", 1, 20, false, null);

		var saved = service.saveEntry(null, command);

		assertThat(saved.locked()).isTrue();
		assertThat(saved.teacherName()).isEqualTo("无需教师");
		assertThat(saved.classroomId()).isNull();
		assertThat(service.schedule("2026-FALL", "ADMIN_CLASS", "class-a")).containsExactly(saved);
	}

	@Test
	void reservedActivitySlotsRejectOrdinaryLessonsAndWrongFixedCourses() {
		var policy = new com.chronos.education.scheduling.model.SchedulePolicy();
		policy.setActivitySlots(List.of(new com.chronos.education.scheduling.model.SchedulePolicy.ActivitySlot(
				1, 5, "meeting", "CLASS-MEETING")));
		var ordinary = new CourseOffering();
		var fixed = fixedOffering();
		fixed.setCourseCode("CLASS-MEETING");
		assertThat(policy.permits(ordinary, 1, 4, 2)).isFalse();
		assertThat(policy.permits(ordinary, 2, 5, 1)).isTrue();
		assertThat(policy.permits(fixed, 1, 5, 1)).isTrue();
		fixed.setCourseCode("LABOR");
		assertThat(policy.permits(fixed, 1, 5, 1)).isFalse();
	}

	@Test
	void wholeSchoolFixedPeriodUsesActiveClassesFromTheServerSideCampusScope() {
		var scope = Set.of("school-a", "campus-a");
		var coursesById = new java.util.HashMap<String, CourseOffering>();
		var classes = List.of(activeClass("class-a", "school-a"), activeClass("class-b", "campus-a"));
		when(administrativeClasses.findByCampusIdInAndStatusOrderByClassCodeAsc(scope, "ACTIVE")).thenReturn(classes);
		for (var administrativeClass : classes) {
			when(administrativeClasses.findById(administrativeClass.getId())).thenReturn(Optional.of(administrativeClass));
		}
		when(offerings.findBySemesterCodeAndOfferingCode(eq("2026-FALL"), anyString())).thenReturn(Optional.empty());
		when(offerings.save(any(CourseOffering.class))).thenAnswer(invocation -> {
			CourseOffering saved = invocation.getArgument(0);
			saved.setId(saved.getOfferingCode());
			coursesById.put(saved.getId(), saved);
			return saved;
		});
		when(offerings.findById(anyString())).thenAnswer(invocation ->
				Optional.ofNullable(coursesById.get(invocation.getArgument(0))));
		when(entries.save(any(ScheduleEntry.class))).thenAnswer(invocation -> invocation.getArgument(0));
		var course = new CourseCatalog();
		course.setId("labor");
		course.setCourseCode("LABOR");
		course.setCourseName("劳动课");
		var command = new FixedClassPeriodCommand("2026-FALL", course.getId(),
				List.of("other-school-class"), 1, 6, 1, 20, true);

		var scheduled = service.createFixedClassPeriods(command, course, scope);

		assertThat(scheduled).extracting(item -> item.teachingClassName())
				.containsExactly("class-a-劳动课", "class-b-劳动课");
		assertThat(scheduled).allMatch(item -> item.locked() && item.classroomId() == null);
		verify(administrativeClasses, never()).findById("other-school-class");
	}

	private AdministrativeClass activeClass(String id, String campusId) {
		var administrativeClass = new AdministrativeClass();
		administrativeClass.setId(id);
		administrativeClass.setClassName(id);
		administrativeClass.setCampusId(campusId);
		administrativeClass.setStatus("ACTIVE");
		return administrativeClass;
	}

	@Test
	void rejectsOverlapWithOrdinaryCourseOfSameClassWithoutStudentRoster() {
		CourseOffering fixed = fixedOffering();
		CourseOffering occupied = new CourseOffering();
		occupied.setId("ordinary");
		occupied.setAdministrativeClassId(fixed.getAdministrativeClassId());
		ScheduleEntry existing = new ScheduleEntry();
		existing.setOfferingId(occupied.getId());
		existing.setWeekPattern("ALL");
		when(offerings.findById(fixed.getId())).thenReturn(Optional.of(fixed));
		when(offerings.findById(occupied.getId())).thenReturn(Optional.of(occupied));
		when(entries.findOverlapping("2026-FALL", 1, 5, 5, 1, 20, null)).thenReturn(List.of(existing));

		var command = new ScheduleEntryCommand("2026-FALL", fixed.getId(), null, 1, 5, 1, "ALL", 1, 20, false, null);
		assertThatThrownBy(() -> service.saveEntry(null, command))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("教学班在相同时间已有课程");
	}

	private CourseOffering fixedOffering() {
		CourseOffering fixed = new CourseOffering();
		fixed.setId("fixed");
		fixed.setSemesterCode("2026-FALL");
		fixed.setTeacherOptional(true);
		fixed.setCampusId("campus-a");
		fixed.setAdministrativeClassId("class-a");
		fixed.setCourseName("班会课");
		return fixed;
	}

	private TeachingClassMember member(String offeringId, String studentId) {
		TeachingClassMember value = new TeachingClassMember();
		value.setOfferingId(offeringId);
		value.setStudentId(studentId);
		value.setEnrollmentStatus("ENROLLED");
		return value;
	}

	@Test
	void rejectsSchedulingOfferingIntoClassroomOfAnotherCampus() {
		CourseOffering offering = new CourseOffering();
		offering.setId("offering-campus-a");
		offering.setSemesterCode("2026-FALL");
		offering.setCampusId("campus-a");
		Classroom classroom = new Classroom();
		classroom.setId("room-campus-b");
		classroom.setCampusId("campus-b");
		when(offerings.findById(offering.getId()))
				.thenReturn(Optional.of(offering));
		when(classrooms.findById(classroom.getId()))
				.thenReturn(Optional.of(classroom));

		ScheduleEntryCommand command = new ScheduleEntryCommand(
				"2026-FALL",
				offering.getId(),
				classroom.getId(),
				1,
				1,
				1,
				"ALL",
				1,
				20,
				false,
				null);

		assertThatThrownBy(() -> service.saveEntry(null, command))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("教学任务和教室必须属于同一校区");
	}
}
