package com.chronos.education.supervision.model;

import com.chronos.model.pojo.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "edu_supervision_assignment")
@Getter
@Setter
@NoArgsConstructor
public class SupervisionAssignment extends BaseEntity {
	@Column(name = "plan_id", nullable = false, length = 64) private String planId;
	@Column(name = "school_id", nullable = false, length = 64) private String schoolId;
	@Column(name = "campus_id", length = 64) private String campusId;
	@Column(name = "supervisor_id", nullable = false, length = 64) private String supervisorId;
	@Column(name = "teacher_id", nullable = false, length = 64) private String teacherId;
	@Column(name = "schedule_entry_id", length = 64) private String scheduleEntryId;
	@Column(name = "observed_course", length = 150) private String observedCourse;
	@Column(name = "observed_location", length = 150) private String observedLocation;
	@Column(name = "observed_starts_at") private LocalDateTime observedStartsAt;
	@Column(name = "observed_ends_at") private LocalDateTime observedEndsAt;
	@Column(name = "patrol_term_code", length = 128) private String patrolTermCode;
	@Column(name = "patrol_occurrence_key", length = 160) private String patrolOccurrenceKey;
	@Column(name = "patrol_department_id", length = 64) private String patrolDepartmentId;
	@Column(name = "patrol_department_name", length = 100) private String patrolDepartmentName;
	@Column(name = "patrol_snapshot", columnDefinition = "text") private String patrolSnapshot;
	@Column(nullable = false, length = 24) private String status = "PENDING";
	@Column(name = "accepted_at") private LocalDateTime acceptedAt;
	@Column(name = "checked_in_at") private LocalDateTime checkedInAt;
	@Column(name = "submitted_at") private LocalDateTime submittedAt;
	@Column(name = "completed_at") private LocalDateTime completedAt;
	@Version @Column(name = "row_version", nullable = false) private Long rowVersion = 0L;
}
