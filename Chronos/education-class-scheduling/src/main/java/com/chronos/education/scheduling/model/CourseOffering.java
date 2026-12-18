package com.chronos.education.scheduling.model;

import java.util.List;

import com.chronos.model.pojo.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 走班教学任务；一个任务代表某学期由教师承担的一门教学班课程。 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(
		name = "edu_course_offering",
		uniqueConstraints = @UniqueConstraint(
				name = "uk_edu_course_offering_code",
				columnNames = { "semester_code", "offering_code" }))
public class CourseOffering extends BaseEntity {
	public static final String GRADE_ONLY = "GRADE_ONLY";
	public static final String TEACHING_RESOURCE_ONLY = "TEACHING_RESOURCE_ONLY";
	public static final String HOMEWORK_ONLY = "HOMEWORK_ONLY";
	public static final String ENROLLMENT_ONLY = "ENROLLMENT_ONLY";

	public static boolean isEnrollmentOffering(String status) {
		return "ACTIVE".equals(status) || ENROLLMENT_ONLY.equals(status);
	}

	public static boolean isSchedulingOffering(String status) {
		return !GRADE_ONLY.equals(status) && !TEACHING_RESOURCE_ONLY.equals(status)
				&& !HOMEWORK_ONLY.equals(status) && !ENROLLMENT_ONLY.equals(status);
	}

	@Column(name = "semester_code", length = 128, nullable = false)
	private String semesterCode;

	@Column(name = "offering_code", length = 64, nullable = false)
	private String offeringCode;

	@Column(name = "course_code", length = 64, nullable = false)
	private String courseCode;

	@Column(name = "course_name", length = 128, nullable = false)
	private String courseName;

	@Column(name = "teaching_class_name", length = 128, nullable = false)
	private String teachingClassName;

	@Column(name = "teacher_optional", nullable = false)
	private boolean teacherOptional;

	@Column(name = "teacher_id", length = 64)
	private String teacherId;

	@Column(name = "teacher_name", length = 128, nullable = false)
	private String teacherName;

	@Column(name = "co_teacher_id", length = 64)
	private String coTeacherId;

	@Column(name = "co_teacher_name", length = 128)
	private String coTeacherName;

	public List<String> teachingTeacherIds() {
		return teachingTeacherIds(null);
	}

	/** A dated substitute takes over the lead teacher's slot, while the co-teacher remains. */
	public List<String> teachingTeacherIds(String substituteTeacherId) {
		String lead = substituteTeacherId == null ? teacherId : substituteTeacherId;
		boolean hasLead = lead != null && !lead.isBlank();
		if (coTeacherId == null || coTeacherId.isBlank() || coTeacherId.equals(lead)) {
			return hasLead ? List.of(lead) : List.of();
		}
		return hasLead ? List.of(lead, coTeacherId) : List.of(coTeacherId);
	}

	public boolean includesTeacher(String id) {
		return id != null && (id.equals(teacherId) || id.equals(coTeacherId));
	}

	public String displayTeacherNames() {
		if (teacherOptional) return "无需教师";
		return coTeacherName == null || coTeacherName.isBlank()
				? teacherName : teacherName + "、" + coTeacherName;
	}

	/** A fixed class period reserves its whole administrative class, including combined courses. */
	public static boolean conflictsWithFixedPeriod(CourseOffering first, CourseOffering second,
			java.util.function.Function<String, List<String>> combinedClasses) {
		if (first == null || second == null || (!first.isTeacherOptional() && !second.isTeacherOptional())) {
			return false;
		}
		CourseOffering fixed = first.isTeacherOptional() ? first : second;
		CourseOffering other = first.isTeacherOptional() ? second : first;
		String classId = fixed.getAdministrativeClassId();
		return classId != null && (classId.equals(other.getAdministrativeClassId())
				|| ("COMBINED".equals(other.getOfferingMode()) && combinedClasses.apply(other.getId()).contains(classId)));
	}

	@Column(name = "student_count", nullable = false)
	private Integer studentCount = 0;

	/** 合班任务由来源行政班同步成员，不再手工维护人数。 */
	@Column(name = "offering_mode", length = 16, nullable = false)
	private String offeringMode = "NORMAL";

	@Column(name = "weekly_lessons", nullable = false)
	private Integer weeklyLessons = 2;

	@Column(name = "preferred_duration_periods", nullable = false)
	private Integer preferredDurationPeriods = 1;

	@Column(name = "week_pattern", length = 16, nullable = false)
	private String weekPattern = "ALL";

	@Column(name = "required_room_type", length = 32)
	private String requiredRoomType;

	@Column(name = "required_equipment_codes", length = 1000)
	private String requiredEquipmentCodes;

	@Column(name = "campus_id", length = 64)
	private String campusId;

	/** 普通教学任务所属的来源行政班；用于学籍转班后的成员同步。 */
	@Column(name = "administrative_class_id", length = 64)
	private String administrativeClassId;

	@Column(name = "term_course_plan_id", length = 64)
	private String termCoursePlanId;

	@Column(name = "status", length = 24, nullable = false)
	private String status = "ACTIVE";
}
