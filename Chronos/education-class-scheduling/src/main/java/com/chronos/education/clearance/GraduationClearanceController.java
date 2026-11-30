package com.chronos.education.clearance;

import com.chronos.commons.model.ResultData;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/education/academic-lifecycle/graduation-audits/clearance")
public class GraduationClearanceController {
	private static final String VIEW = "hasAuthority('education:graduation-audit:view')";
	private static final String MANAGE = "hasAuthority('education:graduation-audit:manage')";
	private static final String VERIFY = "hasAuthority('education:graduation-audit:approve')";
	private final GraduationClearanceService service;

	public record Start(@NotBlank @Size(max=64) String schoolId,@NotBlank @Size(max=64) String qualificationId) {}
	public record Rule(@NotBlank @Size(max=32) String code,@NotBlank @Size(max=120) String label,
			@NotBlank @Size(max=16) String kind,@Size(max=64) String departmentId,boolean active) {}
	public record Verify(@NotNull Boolean passed,@Size(max=1000) String evidence) {}

	@GetMapping @PreAuthorize(VIEW)
	public ResultData<?> page(@RequestParam String schoolId,@RequestParam(defaultValue="") String keyword,
			@RequestParam(defaultValue="") String status,@RequestParam(defaultValue="0") int page,
			@RequestParam(defaultValue="10") int size,Principal actor) {
		return ok(service.page(schoolId,keyword,status,page,size,actor.getName()));
	}

	@PostMapping @PreAuthorize(MANAGE)
	public ResultData<?> start(@Valid @RequestBody Start value,Principal actor) {
		return ok(service.start(value.schoolId(),value.qualificationId(),actor.getName()));
	}

	@GetMapping("/rules") @PreAuthorize(VIEW)
	public ResultData<?> rules(@RequestParam String schoolId,Principal actor) {
		return ok(service.rules(schoolId,actor.getName()));
	}

	@GetMapping("/departments") @PreAuthorize(MANAGE)
	public ResultData<?> departments(@RequestParam String schoolId,Principal actor) {
		return ok(service.departments(schoolId,actor.getName()));
	}

	@PostMapping("/rules") @PreAuthorize(MANAGE)
	public ResultData<?> rule(@RequestParam String schoolId,@Valid @RequestBody Rule value,Principal actor) {
		service.saveRule(schoolId,value.code(),value.label(),value.kind(),value.departmentId(),value.active(),actor.getName());
		return ok(true);
	}

	@GetMapping("/{id}/items") @PreAuthorize(VIEW)
	public ResultData<?> items(@PathVariable String id,Principal actor) {
		return ok(service.items(id,actor.getName()));
	}

	@PostMapping("/{id}/items/{itemId}/verify") @PreAuthorize(VERIFY)
	public ResultData<?> verify(@PathVariable String id,@PathVariable String itemId,
			@Valid @RequestBody Verify value,Principal actor) {
		return ok(service.verify(id,itemId,value.passed(),value.evidence(),actor.getName()));
	}

	@PostMapping("/{id}/complete") @PreAuthorize(VERIFY)
	public ResultData<?> finish(@PathVariable String id,Principal actor) {
		return ok(service.finish(id,actor.getName()));
	}

	private static <T> ResultData<T> ok(T data) {
		return ResultData.<T>builder().code("200").msg("ok").data(data).build();
	}
}
