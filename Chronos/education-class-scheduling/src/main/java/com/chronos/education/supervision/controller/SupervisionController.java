package com.chronos.education.supervision.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.education.supervision.dto.SupervisionDtos.*;
import com.chronos.education.supervision.model.*;
import com.chronos.education.supervision.service.SupervisionCenterService;
import com.chronos.education.supervision.service.SupervisionCheckInProofProvider;
import com.chronos.model.form.FormDefinition;
import com.chronos.model.form.FormField;
import com.chronos.model.form.FormInstance;
import jakarta.validation.Valid;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
public class SupervisionController {
	private final SupervisionCenterService service;

	public SupervisionController(SupervisionCenterService service) {
		this.service = service;
	}

	@GetMapping("/admin/education/supervision/plans")
	@PreAuthorize("hasAuthority('education:supervision:plan:view')")
	public ResultData<List<PlanResponse>> plans(@RequestParam(required = false) String schoolId, Authentication auth) {
		return ok(service.listPlans(auth.getName(), schoolId).stream().map(SupervisionController::plan).toList());
	}

	@PostMapping("/admin/education/supervision/plans")
	@PreAuthorize("hasAuthority('education:supervision:plan:create')")
	public ResultData<PlanResponse> createPlan(@Valid @RequestBody PlanCommand command, Authentication auth) {
		return ok(plan(service.createPlan(auth.getName(), command.name(), command.startDate(),
				command.endDate(), command.campusId(), command.schoolId())));
	}

	@PostMapping("/admin/education/supervision/plans/{id}/publish")
	@PreAuthorize("hasAuthority('education:supervision:plan:publish')")
	public ResultData<PlanResponse> publishPlan(@PathVariable String id, Authentication auth) {
		return ok(plan(service.publishPlan(id, auth.getName())));
	}

	@PostMapping("/admin/education/supervision/plans/{id}/start")
	@PreAuthorize("hasAuthority('education:supervision:plan:update')")
	public ResultData<PlanResponse> startPlan(@PathVariable String id, Authentication auth) {
		return ok(plan(service.startPlan(id, auth.getName())));
	}

	@PostMapping("/admin/education/supervision/plans/{id}/complete")
	@PreAuthorize("hasAuthority('education:supervision:plan:update')")
	public ResultData<PlanResponse> completePlan(@PathVariable String id, Authentication auth) {
		return ok(plan(service.completePlan(id, auth.getName())));
	}

	@PostMapping("/admin/education/supervision/plans/{id}/archive")
	@PreAuthorize("hasAuthority('education:supervision:plan:update')")
	public ResultData<PlanResponse> archivePlan(@PathVariable String id, Authentication auth) {
		return ok(plan(service.archivePlan(id, auth.getName())));
	}

	@PostMapping("/admin/education/supervision/assignments")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<AssignmentResponse> assign(@Valid @RequestBody AssignmentCommand command, Authentication auth) {
		return ok(assignment(service.createAssignment(auth.getName(), command.planId(),
				command.supervisorId(), command.teacherId(), command.scheduleEntryId(), command.campusId())));
	}

	@PostMapping("/admin/education/supervision/assignments/observation")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<AssignmentResponse> observe(@Valid @RequestBody ObservationCommand command, Authentication actor) {
		return ok(assignment(service.assignObservation(actor.getName(), command)));
	}

	@GetMapping("/admin/education/supervision/plans/{id}/observation-teachers")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<List<SupervisionCenterService.TeacherOption>> observationTeachers(
			@PathVariable String id, Authentication actor) {
		return ok(service.observationTeachers(id, actor.getName()));
	}

	@GetMapping("/admin/education/supervision/plans/{id}/assignment-supervisors")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<List<SupervisionCenterService.SupervisorOption>> assignmentSupervisors(
			@PathVariable String id, Authentication actor) {
		return ok(service.assignmentSupervisors(id, actor.getName()));
	}

	@GetMapping("/admin/education/supervision/plans/{id}/assignment-offerings")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<List<com.chronos.education.scheduling.model.CourseOffering>> assignmentOfferings(
			@PathVariable String id, Authentication actor) {
		return ok(service.assignmentOfferings(id, actor.getName()));
	}

	@GetMapping("/admin/education/supervision/plans/{id}/assignment-offerings/{offeringId}/schedule-options")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<List<com.chronos.education.scheduling.model.ScheduleEntry>> assignmentSchedules(
			@PathVariable String id, @PathVariable String offeringId, Authentication actor) {
		return ok(service.assignmentScheduleOptions(id, offeringId, actor.getName()));
	}

	@GetMapping("/portal/education/supervision/tasks")
	@PreAuthorize("hasAuthority('education:supervision:assignment:view')")
	public ResultData<List<AssignmentResponse>> myTasks(Authentication auth) {
		return ok(service.myAssignments(auth.getName()).stream().map(SupervisionController::assignment).toList());
	}

	@GetMapping("/portal/education/supervision/teaching-tasks")
	@PreAuthorize("isAuthenticated()")
	public ResultData<List<AssignmentResponse>> teachingTasks(Authentication auth) {
		return ok(service.teachingAssignments(auth.getName()).stream().map(SupervisionController::assignment).toList());
	}

	@PostMapping("/portal/education/supervision/teaching-tasks/{id}/proof")
	@PreAuthorize("isAuthenticated()")
	public ResultData<SupervisionCheckInProofProvider.Proof> issueProof(
			@PathVariable String id, Authentication auth) {
		return ok(service.issueTeacherProof(id, auth.getName()));
	}

	@PostMapping("/portal/education/supervision/tasks/{id}/accept")
	@PreAuthorize("hasAuthority('education:supervision:assignment:accept')")
	public ResultData<AssignmentResponse> accept(@PathVariable String id, Authentication auth) {
		return ok(assignment(service.accept(id, auth.getName())));
	}

	@PostMapping("/portal/education/supervision/tasks/{id}/check-in")
	@PreAuthorize("hasAuthority('education:supervision:assignment:check-in')")
	public ResultData<AssignmentResponse> checkIn(@PathVariable String id,
			@RequestBody(required = false) CheckInCommand command, Authentication auth) {
		return ok(assignment(service.checkIn(id, auth.getName(), command == null ? null : command.proof())));
	}

	@PostMapping("/portal/education/supervision/tasks/{id}/complete")
	@PreAuthorize("hasAuthority('education:supervision:assignment:update')")
	public ResultData<AssignmentResponse> complete(@PathVariable String id, Authentication auth) {
		return ok(assignment(service.completeAssignment(id, auth.getName())));
	}

	@GetMapping("/portal/education/supervision/evaluation-forms")
	@PreAuthorize("hasAuthority('education:supervision:record:create')")
	public ResultData<List<FormDefinition>> evaluationForms(Authentication auth) {
		return ok(service.evaluationForms(auth.getName()));
	}

	@GetMapping("/portal/education/supervision/evaluation-forms/{formId}/fields")
	@PreAuthorize("hasAuthority('education:supervision:record:create')")
	public ResultData<List<FormField>> evaluationFields(@PathVariable String formId, Authentication auth) {
		return ok(service.evaluationFields(auth.getName(), formId));
	}

	@PostMapping("/portal/education/supervision/tasks/{id}/form")
	@PreAuthorize("hasAuthority('education:supervision:record:create')")
	public ResultData<FormInstance> saveEvaluationForm(@PathVariable String id,
			@Valid @RequestBody EvaluationFormCommand command, Authentication auth) {
		return ok(service.saveEvaluationForm(id, auth.getName(), command.formTemplateId(),
				command.values(), command.draft()));
	}

	@PostMapping("/portal/education/supervision/tasks/{id}/submit")
	@PreAuthorize("hasAuthority('education:supervision:record:create')")
	public ResultData<RecordResponse> submit(@PathVariable String id, @Valid @RequestBody EvaluationCommand command,
			Authentication auth) {
		return ok(record(service.submit(id, auth.getName(), null, null, command.formTemplateId())));
	}

	@GetMapping("/portal/education/supervision/tasks/{id}/record")
	@PreAuthorize("hasAuthority('education:supervision:record:view')")
	public ResultData<RecordResponse> record(@PathVariable String id, Authentication auth) {
		return ok(record(service.getRecordForSupervisor(id, auth.getName())));
	}

	@PostMapping("/admin/education/supervision/records/{recordId}/issues")
	@PreAuthorize("hasAuthority('education:supervision:issue:create')")
	public ResultData<IssueResponse> issue(@PathVariable String recordId, @Valid @RequestBody IssueCommand command,
			Authentication auth) {
		return ok(issue(service.createIssue(recordId, auth.getName(), command.severity(), command.title(),
				command.description(), command.ownerId(), command.dueAt())));
	}

	@GetMapping("/admin/education/supervision/records")
	@PreAuthorize("hasAuthority('education:supervision:issue:create')")
	public ResultData<List<RecordResponse>> records(@RequestParam(required = false) String schoolId, Authentication auth) {
		return ok(service.listRecords(auth.getName(), schoolId).stream().map(SupervisionController::record).toList());
	}

	@GetMapping("/admin/education/supervision/issues")
	@PreAuthorize("hasAuthority('education:supervision:review:create')")
	public ResultData<List<IssueResponse>> issues(@RequestParam(required = false) String schoolId, Authentication auth) {
		return ok(service.listIssues(auth.getName(), schoolId).stream().map(SupervisionController::issue).toList());
	}

	@GetMapping("/portal/education/supervision/issues")
	@PreAuthorize("isAuthenticated()")
	public ResultData<List<IssueResponse>> myIssues(Authentication auth) {
		return ok(service.myIssues(auth.getName()).stream().map(SupervisionController::issue).toList());
	}

	@PostMapping("/portal/education/supervision/issues/{id}/rectify")
	@PreAuthorize("hasAuthority('education:supervision:rectification:create')")
	public ResultData<IssueResponse> rectify(@PathVariable String id, @Valid @RequestBody RectificationCommand command,
			Authentication auth) {
		service.rectify(id, auth.getName(), command.content());
		return ok(issue(service.getIssue(id)));
	}

	@PostMapping("/admin/education/supervision/issues/{id}/review")
	@PreAuthorize("hasAuthority('education:supervision:review:create')")
	public ResultData<IssueResponse> review(@PathVariable String id, @Valid @RequestBody ReviewCommand command,
			Authentication auth) {
		return ok(issue(service.review(id, auth.getName(), command.approved(), command.comment())));
	}

	static PlanResponse plan(SupervisionPlan value) {
		return new PlanResponse(value.getId(), value.getName(), value.getStatus(), value.getStartDate(), value.getEndDate(), value.getSchoolId());
	}
	static AssignmentResponse assignment(SupervisionAssignment value) {
		return new AssignmentResponse(value.getId(), value.getPlanId(), value.getTeacherId(), value.getScheduleEntryId(),
				value.getStatus(), value.getCheckedInAt(), value.getSubmittedAt(), value.getObservedCourse(),
				value.getObservedLocation(), value.getObservedStartsAt(), value.getObservedEndsAt());
	}
	static RecordResponse record(SupervisionRecord value) {
		return new RecordResponse(value.getId(), value.getAssignmentId(), value.getSupervisorId(), value.getTeacherId(),
				value.getFormTemplateId(), value.getFormSnapshotJson(), value.getScheduleContextSnapshotJson(), value.getSubmittedAt());
	}
	static IssueResponse issue(SupervisionIssue value) {
		return new IssueResponse(value.getId(), value.getRecordId(), value.getSeverity(), value.getTitle(), value.getStatus(),
				value.getOwnerId(), value.getDueAt());
	}
	private <T> ResultData<T> ok(T value) {
		return ResultData.<T>builder().code("200").msg("ok").data(value).build();
	}
}
