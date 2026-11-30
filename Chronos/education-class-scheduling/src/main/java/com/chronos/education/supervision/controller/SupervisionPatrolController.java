package com.chronos.education.supervision.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.education.scheduling.service.AcademicCatalogImportService;
import com.chronos.education.supervision.dto.SupervisionDtos.AssignmentResponse;
import com.chronos.education.supervision.dto.SupervisionDtos.IssueResponse;
import com.chronos.education.supervision.dto.SupervisionDtos.PatrolCommand;
import com.chronos.education.supervision.dto.SupervisionDtos.PlanResponse;
import com.chronos.education.supervision.dto.SupervisionDtos.RecordResponse;
import com.chronos.education.supervision.service.SupervisionCenterService;
import com.chronos.education.supervision.service.SupervisionPatrolReport;
import com.chronos.education.supervision.service.SupervisionPatrolSchedule;
import jakarta.validation.Valid;
import java.io.IOException;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/education/supervision")
public class SupervisionPatrolController {
	private final SupervisionCenterService supervision;
	private final SupervisionPatrolReport reports;

	public record ResultPage<T>(List<T> content, long totalElements) {}

	@GetMapping("/patrol/terms")
	@PreAuthorize("hasAnyAuthority('education:supervision:assignment:create','education:supervision:record:view')")
	public ResultData<List<SupervisionPatrolSchedule.TermOption>> terms(@RequestParam String schoolId, Principal actor) {
		return ok(supervision.patrolTerms(actor.getName(), schoolId));
	}

	@GetMapping("/plans/{planId}/patrol-lessons")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<ResultPage<SupervisionPatrolSchedule.Lesson>> lessons(@PathVariable String planId,
			@RequestParam String semesterCode, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
			@RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Principal actor) {
		return paged(supervision.patrolLessons(actor.getName(), planId, semesterCode, date, keyword, paging(page, size)));
	}

	@PostMapping("/assignments/patrol")
	@PreAuthorize("hasAuthority('education:supervision:assignment:create')")
	public ResultData<AssignmentResponse> assign(@Valid @RequestBody PatrolCommand command, Principal actor) {
		return ok(SupervisionController.assignment(supervision.assignPatrol(actor.getName(), command)));
	}

	@GetMapping("/plans/page")
	@PreAuthorize("hasAuthority('education:supervision:plan:view')")
	public ResultData<ResultPage<PlanResponse>> plans(@RequestParam String schoolId,
			@RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "") String status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Principal actor) {
		return paged(supervision.pagePlans(actor.getName(), schoolId, keyword, status, paging(page, size))
				.map(SupervisionController::plan));
	}

	@GetMapping("/records/page")
	@PreAuthorize("hasAnyAuthority('education:supervision:issue:create','education:supervision:review:create')")
	public ResultData<ResultPage<RecordResponse>> records(@RequestParam String schoolId,
			@RequestParam(defaultValue = "") String semesterCode, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Principal actor) {
		return paged(supervision.pageRecords(actor.getName(), schoolId, semesterCode, keyword, paging(page, size))
				.map(SupervisionController::record));
	}

	@GetMapping("/issues/page")
	@PreAuthorize("hasAuthority('education:supervision:review:create')")
	public ResultData<ResultPage<IssueResponse>> issues(@RequestParam String schoolId,
			@RequestParam(defaultValue = "") String semesterCode, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Principal actor) {
		return paged(supervision.pageIssues(actor.getName(), schoolId, semesterCode, keyword, status, paging(page, size))
				.map(SupervisionController::issue));
	}

	@GetMapping("/issues/{id}/rectification")
	@PreAuthorize("hasAuthority('education:supervision:review:create')")
	public ResultData<String> rectification(@PathVariable String id, Principal actor) {
		return ok(supervision.rectificationForReview(actor.getName(), id));
	}

	@GetMapping("/patrol/report")
	@PreAuthorize("hasAuthority('education:supervision:plan:view')")
	public ResultData<ResultPage<SupervisionPatrolReport.Summary>> report(@RequestParam String schoolId,
			@RequestParam String semesterCode, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Principal actor) {
		return paged(reports.page(actor.getName(), schoolId, semesterCode, keyword, paging(page, size)));
	}

	@GetMapping("/patrol/report/export")
	@PreAuthorize("hasAuthority('education:supervision:plan:view')")
	public ResponseEntity<byte[]> export(@RequestParam String schoolId, @RequestParam String semesterCode,
			@RequestParam(defaultValue = "") String keyword, Principal actor) throws IOException {
		return AcademicCatalogImportService.xlsx(reports.workbook(actor.getName(), schoolId, semesterCode, keyword),
				"教务巡堂统计.xlsx");
	}

	private PageRequest paging(int page, int size) {
		return PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100));
	}

	private <T> ResultData<ResultPage<T>> paged(Page<T> value) {
		return ok(new ResultPage<>(value.getContent(), value.getTotalElements()));
	}

	private <T> ResultData<T> ok(T value) {
		return ResultData.<T>builder().code("200").msg("ok").data(value).build();
	}
}
