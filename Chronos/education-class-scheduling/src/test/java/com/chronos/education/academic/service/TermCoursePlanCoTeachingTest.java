package com.chronos.education.academic.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.chronos.education.scheduling.dao.AcademicTermRepository;
import com.chronos.education.scheduling.dao.StudentProfileRepository;
import com.chronos.education.scheduling.dao.TeacherAcademicProfileRepository;
import com.chronos.education.scheduling.model.AcademicTerm;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.education.scheduling.model.StudentProfile;
import com.chronos.education.scheduling.service.AcademicDataService;
import com.chronos.education.scheduling.service.ClassSchedulingService;
import com.chronos.education.scheduling.service.EducationDataScopeService;
import com.chronos.education.scheduling.service.EducationResourceTransactionLock;
import com.chronos.service.iService.IAuditLogService;

class TermCoursePlanCoTeachingTest {
	@Test
	void generatesOneTeachingTaskWithTheLeadAndCourseAssistant() throws Exception {
		JdbcTemplate jdbc = mock(JdbcTemplate.class);
		StudentProfileRepository students = mock(StudentProfileRepository.class);
		ClassSchedulingService scheduling = mock(ClassSchedulingService.class);
		AcademicDataService academic = mock(AcademicDataService.class);
		TermCoursePlanService service = new TermCoursePlanService(jdbc, mock(AcademicTermRepository.class),
				mock(EducationDataScopeService.class), mock(EducationResourceTransactionLock.class), students,
				mock(TeacherAcademicProfileRepository.class), scheduling, academic, mock(IAuditLogService.class));

		AcademicTerm term = new AcademicTerm();
		term.setId("term-id");
		term.setTermCode("SCHOOL:2026-2027-1");
		term.setStatus("ACTIVE");

		var plan = new TermCoursePlanService.PlanRow("plan-id", "class-id", "自动化一班", "自动化培养方案",
				"course-id", "AUTO-101", "电工实训", "subject-id", "电气", "LAB", 4, "school-id", true, null);
		when(jdbc.queryForObject(argThat(sql -> sql.contains("SELECT EXISTS")), eq(Boolean.class), eq(term.getId())))
				.thenReturn(true);
		when(jdbc.query(argThat(sql -> sql.contains("FROM edu_term_course_plan plan")),
				any(RowMapper.class), eq(term.getId()), eq("%%"))).thenReturn(List.of(plan));
		when(jdbc.query(argThat(sql -> sql.contains("FROM edu_course_offering")),
				any(RowMapper.class), eq(plan.id()), eq(term.getTermCode()), eq(plan.classId()),
				eq(plan.courseCode()), eq(plan.id()))).thenReturn(List.of());

		ResultSet lead = mock(ResultSet.class);
		when(lead.getString("id")).thenReturn("lead");
		when(lead.getString("teacher_name")).thenReturn("王老师");
		ResultSet assistant = mock(ResultSet.class);
		when(assistant.getString("id")).thenReturn("assistant");
		when(assistant.getString("teacher_name")).thenReturn("李老师");
		when(jdbc.query(anyString(), any(RowMapper.class), eq(term.getId()), eq(plan.classId()),
				eq(plan.subjectId()), eq(plan.courseId()), eq(true), eq("TEACHER")))
				.thenAnswer(call -> List.of(call.<RowMapper<?>>getArgument(1).mapRow(lead, 0)));
		when(jdbc.query(anyString(), any(RowMapper.class), eq(term.getId()), eq(plan.classId()),
				eq(plan.subjectId()), eq(plan.courseId()), eq(false), eq("ASSISTANT")))
				.thenAnswer(call -> List.of(call.<RowMapper<?>>getArgument(1).mapRow(assistant, 0)));

		StudentProfile student = new StudentProfile();
		student.setId("student-id");
		student.setEnrollmentStatus("ACTIVE");
		when(students.findByAdministrativeClassId(plan.classId())).thenReturn(List.of(student));
		when(scheduling.saveOffering(eq(null), any(CourseOffering.class))).thenAnswer(call -> {
			CourseOffering offering = call.getArgument(1);
			offering.setId("offering-id");
			return offering;
		});

		Map<String, Object> result = service.generateExistingPlans(term, 10, false);

		assertThat(result.get("created")).isEqualTo(1);
		assertThat(result.get("createdOfferingIds")).isEqualTo(List.of("offering-id"));
		var offering = ArgumentCaptor.forClass(CourseOffering.class);
		verify(scheduling).saveOffering(eq(null), offering.capture());
		assertThat(offering.getValue().teachingTeacherIds()).containsExactly("lead", "assistant");
		assertThat(offering.getValue().displayTeacherNames()).isEqualTo("王老师、李老师");
		verify(academic).enrollFromAdministrativeClass("offering-id", "student-id");
	}
}
