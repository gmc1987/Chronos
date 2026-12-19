package com.chronos.education.scheduling.controller;

import java.util.List;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

import com.chronos.commons.model.ResultData;
import com.chronos.education.scheduling.dao.AcademicTermRepository;
import com.chronos.education.scheduling.model.AutoScheduleCommand;
import com.chronos.education.scheduling.model.Classroom;
import com.chronos.education.scheduling.model.ClassroomUnavailableSlot;
import com.chronos.education.scheduling.model.CourseOffering;
import com.chronos.commons.model.PageView;
import com.chronos.education.scheduling.model.ScheduleCandidateView;
import com.chronos.education.scheduling.model.ScheduleCandidateGovernanceCommand;
import com.chronos.education.scheduling.model.ScheduleDiffView;
import com.chronos.education.scheduling.model.ScheduleEntryCommand;
import com.chronos.education.scheduling.model.ScheduleEntryView;
import com.chronos.education.scheduling.model.ScheduleGenerationJob;
import com.chronos.education.scheduling.model.SchedulePlanVersionView;
import com.chronos.education.scheduling.model.SchedulePolicy;
import com.chronos.education.scheduling.model.TeacherTimeConstraint;
import com.chronos.education.scheduling.model.TeacherAcademicProfile;
import com.chronos.education.scheduling.service.AutoSchedulingService;
import com.chronos.education.scheduling.service.AcademicDataService;
import com.chronos.education.scheduling.service.ClassSchedulingService;
import com.chronos.education.scheduling.service.ClassroomManagementService;
import com.chronos.education.scheduling.service.EducationDataScopeService;
import com.chronos.education.scheduling.service.SchedulePlanVersionService;
import com.chronos.education.scheduling.service.ScheduleExcelService;
import com.chronos.education.scheduling.service.ScheduleGenerationJobService;
import com.chronos.education.scheduling.service.ScheduleQualityAnalysisService;
import com.chronos.education.scheduling.service.SchedulePolicyService;

@RestController
public class ClassSchedulingController {
	private final ClassSchedulingService service;
	private final ClassroomManagementService classroomManagement;
	private final AcademicDataService academicData;
	private final SchedulePlanVersionService planVersions;
	private final AutoSchedulingService autoScheduling;
	private final EducationDataScopeService dataScopes;
	private final ScheduleExcelService scheduleExcel;
	private final ScheduleQualityAnalysisService qualityAnalysis;
	private final SchedulePolicyService schedulePolicies;
	private final ScheduleGenerationJobService generationJobs;
	private final AcademicTermRepository terms;

	public ClassSchedulingController(
			ClassSchedulingService service,
			AcademicDataService academicData,
			SchedulePlanVersionService planVersions,
			AutoSchedulingService autoScheduling,
			EducationDataScopeService dataScopes,
			ScheduleExcelService scheduleExcel,
			ScheduleQualityAnalysisService qualityAnalysis,
			SchedulePolicyService schedulePolicies,
			ScheduleGenerationJobService generationJobs,
			ClassroomManagementService classroomManagement,
			AcademicTermRepository terms) {
		this.service = service;
		this.academicData = academicData;
		this.planVersions = planVersions;
		this.autoScheduling = autoScheduling;
		this.dataScopes = dataScopes;
		this.scheduleExcel = scheduleExcel;
		this.qualityAnalysis = qualityAnalysis;
		this.schedulePolicies = schedulePolicies;
		this.generationJobs = generationJobs;
		this.classroomManagement = classroomManagement;
		this.terms = terms;
	}

	@GetMapping("/admin/education/schedule-dimension-options")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<Map<String, ?>> scheduleDimensionOptions(
			@RequestParam String semesterCode,
			@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());

		/*
		 * 周课表的查询对象属于排课上下文，不能依赖教师、学生等基础数据菜单权限。
		 * 轻量查询对象仍按当前用户数据范围返回；学生数量较大，改走独立分页接口，
		 * 避免加载课表时一次查询和序列化全部学生档案。
		 */
		var campusIds = dataScopes.scheduleOrganizationCampuses(scope, organizationId);
		var offerings = dataScopes.visibleOfferings(scope, service.offerings(semesterCode));
		var teachers = academicData.teachers(scope);
		var classes = academicData.administrativeClasses(scope);
		var classrooms = dataScopes.visibleClassrooms(scope, service.classrooms()).stream()
				.filter(Classroom::allowsScheduling).toList();
		if (campusIds != null) {
			offerings = offerings.stream().filter(item -> campusIds.contains(item.getCampusId())).toList();
			var teacherIds = offerings.stream().flatMap(offering -> offering.teachingTeacherIds().stream()).collect(java.util.stream.Collectors.toSet());
			teachers = teachers.stream().filter(item -> teacherIds.contains(item.getId())).toList();
			classes = classes.stream().filter(item -> campusIds.contains(item.getCampusId())).toList();
			classrooms = classrooms.stream().filter(item -> campusIds.contains(item.getCampusId())).toList();
		}
		var majorIds = classes.stream().map(item -> item.getMajorId()).collect(java.util.stream.Collectors.toSet());
		var majors = academicData.visibleMajors(organizationId == null ? null : java.util.Set.of(organizationId))
				.stream().filter(item -> majorIds.contains(item.getId())).toList();
		var term = terms.findByTermCode(semesterCode);
		boolean manageTerm = scope.fullAccess() || term
				.map(value -> canManageTerm(authentication, value.getOrganizationId())).orElse(false);
		List<TeacherAcademicProfile> teachingTaskTeachers = List.of();
		if (manageTerm && term.isPresent()) {
			Set<String> termCampuses = dataScopes.scheduleOrganizationCampuses(scope, term.get().getOrganizationId());
			if (campusIds != null) {
				termCampuses.retainAll(campusIds);
			}
			teachingTaskTeachers = dataScopes.schedulingTeacherOptions(term.get().getId(), termCampuses);
		}
		return ok(Map.of("fullAccess", scope.fullAccess(), "termManagement", manageTerm,
				"teachers", teachers, "teachingTaskTeachers", teachingTaskTeachers, "teachingClasses", offerings,
				"administrativeClasses", classes, "classrooms", classrooms, "majors", majors));
	}

	@GetMapping("/admin/education/schedule-student-options")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<PageView<StudentScheduleOption>> scheduleStudentOptions(
			@RequestParam(required = false, defaultValue = "") String keyword,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size,
			@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		return ok(PageView.from(academicData.scheduleStudentOptions(scope, keyword, page, size,
				dataScopes.scheduleOrganizationCampuses(scope, organizationId))
				.map(student -> new StudentScheduleOption(
						student.getId(), student.getStudentNo(), student.getStudentName()))));
	}

	public record StudentScheduleOption(String id, String studentNo, String studentName) {
	}

	@PostMapping("/admin/education/schedule-generation-jobs")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<ScheduleGenerationJob> submitGenerationJob(
			@RequestBody AutoScheduleCommand command,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, command == null ? null : command.semesterCode());
		return ok(generationJobs.submit(command, authentication.getName()));
	}

	@GetMapping("/admin/education/schedule-generation-jobs")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<List<ScheduleGenerationJob>> generationJobs(
			@RequestParam String semesterCode,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, semesterCode);
		return ok(generationJobs.list(semesterCode));
	}

	@PostMapping("/admin/education/schedule-generation-jobs/{id}/cancel")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<ScheduleGenerationJob> cancelGenerationJob(
			@PathVariable String id,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, generationJobs.require(id).getSemesterCode());
		return ok(generationJobs.cancel(id, authentication.getName()));
	}

	@GetMapping("/admin/education/schedule-policy")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<SchedulePolicy> schedulePolicy(
			@RequestParam String semesterCode,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, semesterCode);
		return ok(schedulePolicies.resolve(semesterCode));
	}

	@PutMapping("/admin/education/schedule-policy")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<SchedulePolicy> saveSchedulePolicy(
			@RequestBody SchedulePolicy policy,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, policy == null ? null : policy.getSemesterCode());
		return ok(schedulePolicies.save(policy, authentication.getName()));
	}

	@PutMapping("/admin/education/schedule-policy/activity-slots")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	@org.springframework.transaction.annotation.Transactional
	public ResultData<SchedulePolicy> saveActivitySlots(@RequestBody ActivitySlotsCommand command,
			Authentication authentication) {
		var campuses = fixedPeriodCampuses(authentication, command.semesterCode());
		String semester = command.semesterCode().strip();
		service.lockFixedActivityRules(semester);
		if (command.slots() == null || command.slots().size() > 20) {
			throw new IllegalArgumentException("最多配置 20 个固定活动节次");
		}
		var periods = new java.util.HashSet<Integer>();
		var courseIds = new java.util.HashSet<String>();
		var slots = command.slots().stream().map(slot -> {
			if (slot == null || slot.dayOfWeek() < 1 || slot.dayOfWeek() > 7
					|| slot.periodNo() < 1 || slot.periodNo() > 20
					|| !periods.add((slot.dayOfWeek() - 1) * 20 + slot.periodNo())
					|| slot.courseId() == null || slot.courseId().isBlank() || !courseIds.add(slot.courseId())) {
				throw new IllegalArgumentException("请选择有效且互不重复的节次和课程");
			}
			var course = academicData.courseById(slot.courseId());
			if (!Boolean.TRUE.equals(course.getEnabled())
					|| course.getOrganizationId() != null && !campuses.contains(course.getOrganizationId())) {
				throw new IllegalArgumentException("课程未启用或不属于当前排课机构");
			}
			return new SchedulePolicy.ActivitySlot(slot.dayOfWeek(), slot.periodNo(), course.getId(), course.getCourseCode());
		}).toList();
		return ok(schedulePolicies.saveActivitySlots(semester, slots, authentication.getName()));
	}

	public record ActivitySlotsCommand(String semesterCode, List<SchedulePolicy.ActivitySlot> slots) {
	}

	@GetMapping("/admin/education/schedules/quality-analysis")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<Map<String, Object>> scheduleQuality(
			@RequestParam String semesterCode,
			Authentication authentication) {
		var campuses = fixedPeriodCampuses(authentication, semesterCode);
		return ok(qualityAnalysis.analyze(semesterCode, campuses));
	}

	@GetMapping(
			value = "/admin/education/schedules/import-template",
			produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:create','education:scheduling:manage')")
	public ResponseEntity<byte[]> scheduleImportTemplate(Authentication authentication) {
		requireFullDataAccess(authentication);
		return excel("课表导入模板.xlsx", scheduleExcel.template());
	}

	@PostMapping(
			value = "/admin/education/schedules/import",
			consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:create','education:scheduling:manage')")
	public ResultData<Map<String, Object>> importSchedules(
			@RequestParam String semesterCode,
			@RequestParam(defaultValue = "false") boolean dryRun,
			@RequestPart("file") MultipartFile file,
			Authentication authentication) {
		requireFullDataAccess(authentication);
		return ok(scheduleExcel.importFile(
				semesterCode,
				file,
				dryRun,
				authentication.getName()));
	}

	@GetMapping(
			value = "/admin/education/schedules/export",
			produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResponseEntity<byte[]> exportSchedules(
			@RequestParam String semesterCode,
			@RequestParam(defaultValue = "ALL") String dimension,
			@RequestParam(required = false) String targetId,
			@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		dataScopes.assertScheduleDimensionAccess(scope, dimension, targetId);
		var campusIds = dataScopes.scheduleOrganizationCampuses(scope, organizationId);
		return excel(
				"课表-" + semesterCode + ".xlsx",
				scheduleExcel.export(
						semesterCode,
						dimension,
						targetId,
						authentication.getName(), campusIds));
	}

	private ResponseEntity<byte[]> excel(String filename, byte[] content) {
		return ResponseEntity.ok()
				.header(
						HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment()
								.filename(filename, StandardCharsets.UTF_8)
								.build()
								.toString())
				.contentType(MediaType.parseMediaType(
						"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
				.body(content);
	}

	@GetMapping("/admin/education/schedule-versions")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<List<SchedulePlanVersionView>> scheduleVersions(
			@RequestParam String semesterCode,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, semesterCode);
		return ok(planVersions.versions(semesterCode));
	}

	@PostMapping("/admin/education/schedule-versions/publish")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<SchedulePlanVersionView> publishSchedule(
			@RequestParam String semesterCode,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, semesterCode);
		return ok(SchedulePlanVersionView.from(
				planVersions.publish(semesterCode, authentication.getName())));
	}

	@PostMapping("/admin/education/schedule-versions/{id}/rollback")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<SchedulePlanVersionView> rollbackSchedule(
			@PathVariable String id,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, planVersions.versionSemesterCode(id));
		return ok(SchedulePlanVersionView.from(
				planVersions.rollback(id, authentication.getName())));
	}

	@GetMapping("/admin/education/schedule-versions/publication-preview")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<ScheduleDiffView> publicationPreview(
			@RequestParam String semesterCode,
			Authentication authentication) {
		var campuses = requireCandidateTermAccess(authentication, semesterCode);
		return ok(autoScheduling.publicationPreview(
				semesterCode,
				planVersions.latestPublishedEntries(semesterCode), campuses));
	}

	@PostMapping("/admin/education/schedule-candidates/generate")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<List<ScheduleCandidateView>> generateCandidates(
			@RequestBody AutoScheduleCommand command,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, command == null ? null : command.semesterCode());
		return ok(autoScheduling.generate(command, authentication.getName()));
	}

	@GetMapping("/admin/education/schedule-candidates")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<List<ScheduleCandidateView>> scheduleCandidates(
			@RequestParam String semesterCode,
			Authentication authentication) {
		return ok(autoScheduling.list(semesterCode, requireCandidateTermAccess(authentication, semesterCode)));
	}

	@GetMapping("/admin/education/schedule-candidates/compare")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<List<ScheduleCandidateView>> compareCandidates(
			@RequestParam List<String> ids,
			Authentication authentication) {
		if (ids.size() < 2 || ids.size() > 5) {
			throw new IllegalArgumentException("请选择 2 到 5 个候选方案进行对比");
		}
		for (String id : ids) {
			requireCandidateAccess(authentication, id);
		}
		return ok(autoScheduling.compare(ids));
	}

	@GetMapping("/admin/education/schedule-candidates/{id}/preview")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<ScheduleDiffView> candidatePreview(
			@PathVariable String id,
			Authentication authentication) {
		return ok(autoScheduling.preview(id, requireCandidateAccess(authentication, id)));
	}

	@PutMapping("/admin/education/schedule-candidates/{id}/governance")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<ScheduleCandidateView> updateCandidateGovernance(
			@PathVariable String id,
			@RequestBody ScheduleCandidateGovernanceCommand command,
			Authentication authentication) {
		requireCandidateAccess(authentication, id);
		return ok(autoScheduling.updateGovernance(id, command, authentication.getName()));
	}

	@PostMapping("/admin/education/schedule-candidates/{id}/submit-review")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<ScheduleCandidateView> submitCandidateReview(
			@PathVariable String id,
			Authentication authentication) {
		requireCandidateAccess(authentication, id);
		return ok(autoScheduling.submitReview(id, authentication.getName()));
	}

	@PostMapping("/admin/education/schedule-candidates/{id}/review")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:review','education:scheduling:manage')")
	public ResultData<ScheduleCandidateView> reviewCandidate(
			@PathVariable String id,
			@RequestParam boolean approved,
			@RequestParam(required = false) String comment,
			Authentication authentication) {
		requireCandidateAccess(authentication, id);
		return ok(autoScheduling.review(
				id,
				approved,
				comment,
				authentication.getName()));
	}

	@PostMapping("/admin/education/schedule-candidates/{id}/apply")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<ScheduleCandidateView> applyCandidate(
			@PathVariable String id,
			Authentication authentication) {
		requireCandidateAccess(authentication, id);
		return ok(autoScheduling.apply(id, authentication.getName()));
	}

	@PostMapping("/admin/education/schedule-candidates/{id}/discard")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<ScheduleCandidateView> discardCandidate(
			@PathVariable String id,
			Authentication authentication) {
		requireCandidateAccess(authentication, id);
		return ok(autoScheduling.discard(id, authentication.getName()));
	}

	@GetMapping("/admin/education/course-offerings")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<?> offerings(
			@RequestParam String semesterCode,
			@RequestParam(required = false) String organizationId,
			@RequestParam(required = false) Integer page,
			@RequestParam(required = false) Integer size,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		List<CourseOffering> visible = dataScopes.visibleOfferings(
				scope,
				service.offerings(semesterCode));
		var campuses = dataScopes.scheduleOrganizationCampuses(scope, organizationId);
		if (campuses != null) {
			visible = visible.stream().filter(item -> campuses.contains(item.getCampusId())).toList();
		}
		return page == null && size == null
				? ok(visible)
				: ok(PageView.from(
						visible,
						page == null ? 0 : page,
						size == null ? 10 : size));
	}

	@PostMapping("/admin/education/course-offerings")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:create','education:scheduling:manage')")
	public ResultData<CourseOffering> createOffering(
			@RequestBody CourseOffering command,
			Authentication authentication) {
		dataScopes.assertOfferingAccess(
				dataScopes.resolve(authentication.getName()),
				command);
		if (command.isTeacherOptional()) {
			dataScopes.assertClassAccess(dataScopes.resolve(authentication.getName()), command.getAdministrativeClassId());
			if (!fixedPeriodCampuses(authentication, command.getSemesterCode()).contains(command.getCampusId())) {
				throw new IllegalArgumentException("教学任务不属于当前学期的机构范围");
			}
		}
		validateCoTeacher(authentication, command);
		return ok(service.saveOffering(null, command));
	}

	@PutMapping("/admin/education/course-offerings/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:update','education:scheduling:manage')")
	public ResultData<CourseOffering> updateOffering(
			@PathVariable String id,
			@RequestBody CourseOffering command,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		dataScopes.assertOfferingAccess(scope, id);
		dataScopes.assertOfferingAccess(scope, command);
		if (command.isTeacherOptional()) {
			dataScopes.assertClassAccess(dataScopes.resolve(authentication.getName()), command.getAdministrativeClassId());
			if (!fixedPeriodCampuses(authentication, command.getSemesterCode()).contains(command.getCampusId())) {
				throw new IllegalArgumentException("教学任务不属于当前学期的机构范围");
			}
		}
		validateCoTeacher(authentication, command);
		return ok(service.saveOffering(id, command));
	}

	@DeleteMapping("/admin/education/course-offerings/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:delete','education:scheduling:manage')")
	public ResultData<Void> deleteOffering(
			@PathVariable String id,
			Authentication authentication) {
		dataScopes.assertOfferingAccess(
				dataScopes.resolve(authentication.getName()),
				id);
		service.deleteOffering(id);
		return ok(null);
	}

	@GetMapping("/admin/education/classrooms")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:resource:venue:view','education:resource:venue:manage')")
	public ResultData<?> classrooms(
			@RequestParam(required = false) String organizationId,
			@RequestParam(defaultValue = "SCHEDULING") VenueUsage usage,
			@RequestParam(required = false) Integer page,
			@RequestParam(required = false) Integer size,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		List<Classroom> visible = dataScopes.visibleClassrooms(scope, service.classrooms()).stream()
				.filter(usage == VenueUsage.EXAM ? Classroom::allowsExams : Classroom::allowsScheduling).toList();
		var campuses = dataScopes.scheduleOrganizationCampuses(scope, organizationId);
		if (campuses != null) {
			visible = visible.stream().filter(item -> campuses.contains(item.getCampusId())).toList();
		}
		return page == null && size == null
				? ok(visible)
				: ok(PageView.from(
						visible,
						page == null ? 0 : page,
						size == null ? 10 : size));
	}

	public enum VenueUsage { SCHEDULING, EXAM }

	@PostMapping("/admin/education/classrooms")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:resource:venue:create','education:resource:venue:manage')")
	public ResultData<Classroom> createClassroom(
			@RequestBody Classroom command,
			Authentication authentication) {
		dataScopes.assertClassroomAccess(
				dataScopes.resolve(authentication.getName()),
				command);
		command.setId(null);
		return ok(classroomManagement.saveRoom(command.getCampusId(), command));
	}

	@PutMapping("/admin/education/classrooms/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:resource:venue:update','education:resource:venue:manage')")
	public ResultData<Classroom> updateClassroom(
			@PathVariable String id,
			@RequestBody Classroom command,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		dataScopes.assertClassroomAccess(scope, id);
		dataScopes.assertClassroomAccess(scope, command);
		if (command.getFloorId() == null) return ok(service.saveClassroom(id, command));
		command.setId(id);
		return ok(classroomManagement.saveRoom(command.getCampusId(), command));
	}

	@DeleteMapping("/admin/education/classrooms/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:resource:venue:delete','education:resource:venue:manage')")
	public ResultData<Void> deleteClassroom(
			@PathVariable String id,
			Authentication authentication) {
		dataScopes.assertClassroomAccess(
				dataScopes.resolve(authentication.getName()),
				id);
		service.deleteClassroom(id);
		return ok(null);
	}

	@GetMapping("/admin/education/schedules")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<List<ScheduleEntryView>> schedule(
			@RequestParam String semesterCode,
			@RequestParam(defaultValue = "ALL") String dimension,
			@RequestParam(required = false) String targetId,
			@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		dataScopes.assertScheduleDimensionAccess(scope, dimension, targetId);
		var campusIds = dataScopes.scheduleOrganizationCampuses(scope, organizationId);
		return ok(service.schedule(semesterCode, dimension, targetId, campusIds));
	}

	@PostMapping("/admin/education/schedules/fixed-class-periods")
	@PreAuthorize("@iamAuthorization.has(authentication,'education:scheduling:manage')")
	public ResultData<List<ScheduleEntryView>> createFixedClassPeriods(
			@RequestBody com.chronos.education.scheduling.model.FixedClassPeriodCommand command, Authentication authentication) {
		if (!command.allClasses() && (command.classIds() == null || command.classIds().isEmpty()
				|| command.classIds().size() > 200
				|| command.classIds().stream().anyMatch(id -> id == null || id.isBlank()))) {
			throw new IllegalArgumentException("请选择 1 至 200 个行政班");
		}
		var campuses = fixedPeriodCampuses(authentication, command.semesterCode());
		var term = terms.findByTermCode(command.semesterCode().strip()).orElseThrow();
		if (command.endWeek() != null && term.getWeekCount() != null && command.endWeek() > term.getWeekCount()) {
			throw new IllegalArgumentException("结束周不能超过本学期教学周数");
		}
		var scope = dataScopes.resolve(authentication.getName());
		var course = academicData.courseById(command.courseId());
		if (!Boolean.TRUE.equals(course.getEnabled())
				|| course.getOrganizationId() != null && !campuses.contains(course.getOrganizationId())) {
			throw new IllegalArgumentException("课程未启用或不属于当前排课机构");
		}
		if (!command.allClasses()) {
			command.classIds().forEach(id -> dataScopes.assertClassAccess(scope, id));
		}
		return ok(service.createFixedClassPeriods(command, course, campuses));
	}

	@PostMapping("/admin/education/schedules")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:create','education:scheduling:manage')")
	public ResultData<ScheduleEntryView> createEntry(
			@RequestBody ScheduleEntryCommand command,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		dataScopes.assertOfferingAccess(scope, command.offeringId());
		if (command.classroomId() != null && !command.classroomId().isBlank()) {
			dataScopes.assertClassroomAccess(scope, command.classroomId());
		}
		return ok(service.saveEntry(null, command));
	}

	@PutMapping("/admin/education/schedules/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:update','education:scheduling:manage')")
	public ResultData<ScheduleEntryView> updateEntry(
			@PathVariable String id,
			@RequestBody ScheduleEntryCommand command,
			Authentication authentication) {
		var scope = dataScopes.resolve(authentication.getName());
		dataScopes.assertScheduleEntryAccess(scope, id);
		dataScopes.assertOfferingAccess(scope, command.offeringId());
		if (command.classroomId() != null && !command.classroomId().isBlank()) {
			dataScopes.assertClassroomAccess(scope, command.classroomId());
		}
		return ok(service.saveEntry(id, command));
	}

	@DeleteMapping("/admin/education/schedules/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:delete','education:scheduling:manage')")
	public ResultData<Void> deleteEntry(
			@PathVariable String id,
			Authentication authentication) {
		dataScopes.assertScheduleEntryAccess(
				dataScopes.resolve(authentication.getName()),
				id);
		service.deleteEntry(id);
		return ok(null);
	}

	@GetMapping("/admin/education/teacher-time-constraints")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<List<TeacherTimeConstraint>> teacherConstraints(
			@RequestParam String semesterCode,
			Authentication authentication) {
		requireCandidateTermAccess(authentication, semesterCode);
		return ok(dataScopes.visibleTeacherConstraints(
				dataScopes.resolve(authentication.getName()),
				service.teacherConstraints(semesterCode)));
	}

	@PostMapping("/admin/education/teacher-time-constraints")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:create','education:scheduling:manage')")
	public ResultData<TeacherTimeConstraint> createTeacherConstraint(
			@RequestBody TeacherTimeConstraint command,
			Authentication authentication) {
		requireConstraintTeacher(authentication, command.getSemesterCode(), command.getTeacherId());
		return ok(service.saveTeacherConstraint(null, command));
	}

	@PutMapping("/admin/education/teacher-time-constraints/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:update','education:scheduling:manage')")
	public ResultData<TeacherTimeConstraint> updateTeacherConstraint(
			@PathVariable String id,
			@RequestBody TeacherTimeConstraint command,
			Authentication authentication) {
		TeacherTimeConstraint current = service.teacherConstraint(id);
		requireCandidateTermAccess(authentication, current.getSemesterCode());
		dataScopes.assertTeacherAccess(dataScopes.resolve(authentication.getName()), current.getTeacherId());
		if (!current.getSemesterCode().equals(command.getSemesterCode())) {
			throw new IllegalArgumentException("教师时间约束不能转移到其他学期");
		}
		requireConstraintTeacher(authentication, command.getSemesterCode(), command.getTeacherId());
		return ok(service.saveTeacherConstraint(id, command));
	}

	@DeleteMapping("/admin/education/teacher-time-constraints/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:delete','education:scheduling:manage')")
	public ResultData<Void> deleteTeacherConstraint(
			@PathVariable String id,
			Authentication authentication) {
		TeacherTimeConstraint current = service.teacherConstraint(id);
		requireCandidateTermAccess(authentication, current.getSemesterCode());
		dataScopes.assertTeacherAccess(
				dataScopes.resolve(authentication.getName()),
				current.getTeacherId());
		service.deleteTeacherConstraint(id);
		return ok(null);
	}

	@GetMapping("/admin/education/classroom-unavailable-slots")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:view','education:scheduling:manage')")
	public ResultData<List<ClassroomUnavailableSlot>> classroomUnavailableSlots(
			@RequestParam String semesterCode, Authentication authentication) {
		var campuses = constraintCampuses(authentication, semesterCode);
		return ok(service.unavailableSlots(semesterCode).stream()
				.filter(value -> dataScopes.classroomInCampuses(value.getClassroomId(), campuses))
				.toList());
	}

	@PostMapping("/admin/education/classroom-unavailable-slots")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:create','education:scheduling:manage')")
	public ResultData<ClassroomUnavailableSlot> createClassroomUnavailableSlot(
			@RequestBody ClassroomUnavailableSlot command,
			Authentication authentication) {
		requireConstraintClassroom(authentication, command.getSemesterCode(), command.getClassroomId());
		return ok(service.saveUnavailableSlot(null, command));
	}

	@PutMapping("/admin/education/classroom-unavailable-slots/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:update','education:scheduling:manage')")
	public ResultData<ClassroomUnavailableSlot> updateClassroomUnavailableSlot(
			@PathVariable String id,
			@RequestBody ClassroomUnavailableSlot command,
			Authentication authentication) {
		ClassroomUnavailableSlot current = service.unavailableSlot(id);
		requireConstraintClassroom(authentication, current.getSemesterCode(), current.getClassroomId());
		if (!current.getSemesterCode().equals(command.getSemesterCode())) {
			throw new IllegalArgumentException("教室不可用时段不能转移到其他学期");
		}
		requireConstraintClassroom(authentication, command.getSemesterCode(), command.getClassroomId());
		return ok(service.saveUnavailableSlot(id, command));
	}

	@DeleteMapping("/admin/education/classroom-unavailable-slots/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'education:scheduling:delete','education:scheduling:manage')")
	public ResultData<Void> deleteClassroomUnavailableSlot(@PathVariable String id, Authentication authentication) {
		ClassroomUnavailableSlot current = service.unavailableSlot(id);
		requireConstraintClassroom(authentication, current.getSemesterCode(), current.getClassroomId());
		service.deleteUnavailableSlot(id);
		return ok(null);
	}

	private void validateCoTeacher(Authentication authentication, CourseOffering command) {
		if (command.getCoTeacherId() == null || command.getCoTeacherId().isBlank()) return;
		String teacherId = command.getCoTeacherId().trim();
		String semesterCode = command.getSemesterCode();
		Set<String> campuses = fixedPeriodCampuses(authentication, semesterCode);
		var term = terms.findByTermCode(semesterCode.strip()).orElseThrow();
		command.setCoTeacherName(dataScopes.activeCoTeacherName(teacherId, term.getId(), campuses));
	}

	private void requireConstraintTeacher(Authentication authentication, String semesterCode, String teacherId) {
		requireCandidateTermAccess(authentication, semesterCode);
		var term = terms.findByTermCode(semesterCode)
				.orElseThrow(() -> new IllegalArgumentException("学期不存在"));
		var scope = dataScopes.resolve(authentication.getName());
		dataScopes.assertTeacherForTerm(scope, teacherId, term.getId(),
				dataScopes.scheduleOrganizationCampuses(scope, term.getOrganizationId()));
	}

	private Set<String> constraintCampuses(Authentication authentication, String semesterCode) {
		requireCandidateTermAccess(authentication, semesterCode);
		var term = terms.findByTermCode(semesterCode)
				.orElseThrow(() -> new IllegalArgumentException("学期不存在"));
		return dataScopes.scheduleOrganizationCampuses(dataScopes.resolve(authentication.getName()), term.getOrganizationId());
	}

	private void requireConstraintClassroom(Authentication authentication, String semesterCode, String classroomId) {
		if (!dataScopes.classroomInCampuses(classroomId, constraintCampuses(authentication, semesterCode))) {
			throw new AccessDeniedException("教室不属于所选机构学期");
		}
	}

	private <T> ResultData<T> ok(T data) {
		return ResultData.<T>builder().code("200").msg("ok").data(data).build();
	}

	private void requireFullDataAccess(Authentication authentication) {
		dataScopes.assertFullAccess(dataScopes.resolve(authentication.getName()));
	}

	private Set<String> requireCandidateAccess(Authentication authentication, String candidateId) {
		Set<String> campuses = requireCandidateTermAccess(authentication, autoScheduling.candidateSemesterCode(candidateId));
		autoScheduling.assertCandidateCampuses(candidateId, campuses);
		return campuses;
	}

	private boolean canManageTerm(Authentication authentication, String organizationId) {
		try {
			dataScopes.scheduleReviewCampuses(authentication.getName(), organizationId);
			return true;
		} catch (org.springframework.security.access.AccessDeniedException ex) {
			return false;
		}
	}

	// 全局管理员的候选方案范围是全局，固定课仍必须限定在所选学期的机构内。
	private Set<String> fixedPeriodCampuses(Authentication authentication, String semesterCode) {
		Set<String> campuses = requireCandidateTermAccess(authentication, semesterCode);
		if (campuses != null) {
			return campuses;
		}
		var term = terms.findByTermCode(semesterCode.strip()).orElseThrow();
		return dataScopes.scheduleOrganizationCampuses(dataScopes.resolve(authentication.getName()), term.getOrganizationId());
	}

	private Set<String> requireCandidateTermAccess(Authentication authentication, String semesterCode) {
		if (semesterCode == null || semesterCode.isBlank()) {
			throw new IllegalArgumentException("请选择排课学期");
		}
		var term = terms.findByTermCode(semesterCode.strip())
				.orElseThrow(() -> new IllegalArgumentException("排课方案所属学期不存在"));
		return dataScopes.scheduleReviewCampuses(authentication.getName(), term.getOrganizationId());
	}
}
