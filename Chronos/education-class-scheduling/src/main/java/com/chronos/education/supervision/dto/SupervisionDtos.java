package com.chronos.education.supervision.dto;

import jakarta.validation.constraints.*;
import jakarta.validation.Valid;
import java.time.*;
import java.util.*;
import com.chronos.education.supervision.service.SupervisionCheckInProofProvider.Proof;

public final class SupervisionDtos {
	private SupervisionDtos() {}

	public record PlanCommand(
			@NotBlank @Size(max = 200) String name,
			@NotNull LocalDate startDate,
			@NotNull LocalDate endDate,
			@Size(max = 64) String campusId,
			@Size(max = 64) String schoolId) {}

	public record AssignmentCommand(
			@NotBlank @Size(max = 64) String planId,
			@NotBlank @Size(max = 64) String supervisorId,
			@NotBlank @Size(max = 64) String teacherId,
			@NotBlank @Size(max = 64) String scheduleEntryId,
			@Size(max = 64) String campusId) {}

	public record ObservationCommand(
			@NotBlank @Size(max = 64) String planId,
			@NotBlank @Size(max = 64) String supervisorId,
			@NotBlank @Size(max = 64) String teacherId,
			@NotBlank @Size(max = 150) String course,
			@NotBlank @Size(max = 150) String location,
			@NotNull LocalDateTime startsAt,
			@NotNull LocalDateTime endsAt) {}

	public record PatrolCommand(
			@NotBlank @Size(max = 64) String planId,
			@NotBlank @Size(max = 64) String supervisorId,
			@NotBlank @Size(max = 128) String semesterCode,
			@NotNull LocalDate date,
			@NotBlank @Size(max = 160) String occurrenceKey,
			@NotBlank @Size(max = 64) String revision) {}

	public record EvaluationCommand(
			@NotBlank String formTemplateId) {}

	public record EvaluationFormCommand(
			@NotBlank String formTemplateId,
			Map<String, Object> values,
			boolean draft) {}

	public record CheckInCommand(@NotNull @Valid Proof proof) {}

	public record IssueCommand(
			@NotBlank @Size(max = 16) String severity,
			@NotBlank @Size(max = 200) String title,
			@Size(max = 10000) String description,
			@Size(max = 64) String ownerId,
			LocalDateTime dueAt) {}

	public record RectificationCommand(@NotBlank @Size(max = 10000) String content) {}

	public record ReviewCommand(@NotNull Boolean approved, @Size(max = 2000) String comment) {}

	public record PlanResponse(String id, String name, String status, LocalDate startDate, LocalDate endDate, String schoolId) {}
	public record AssignmentResponse(String id, String planId, String teacherId, String scheduleEntryId, String status,
			LocalDateTime checkedInAt, LocalDateTime submittedAt, String observedCourse,
			String observedLocation, LocalDateTime observedStartsAt, LocalDateTime observedEndsAt) {}
	public record RecordResponse(String id, String assignmentId, String supervisorId, String teacherId,
			String formTemplateId, String formSnapshotJson, String scheduleContextSnapshotJson, LocalDateTime submittedAt) {}
	public record IssueResponse(String id, String recordId, String severity, String title, String status,
			String ownerId, LocalDateTime dueAt) {}
}
