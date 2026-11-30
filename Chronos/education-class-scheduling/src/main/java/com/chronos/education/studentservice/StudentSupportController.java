package com.chronos.education.studentservice;

import com.chronos.commons.model.ResultData;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/education/student-services")
public class StudentSupportController {
	private static final String VIEW = "hasAuthority('education:student-services:view')";
	private static final String MANAGE = "hasAuthority('education:student-services:manage')";
	private static final String REVIEW = "hasAuthority('education:student-services:review')";
	private final StudentSupportService service;

	public record Decision(@NotNull Boolean approved,@Size(max=1000) String note) {}
	public record Issue(@Size(max=80) String certificateNo,Integer quantity) {}

	@GetMapping @PreAuthorize(VIEW)
	public ResultData<?> page(@RequestParam String schoolId,@RequestParam String kind,
			@RequestParam(defaultValue="") String termId,@RequestParam(defaultValue="") String status,
			@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="0") int page,
			@RequestParam(defaultValue="10") int size,Principal actor) {
		return ok(service.page(schoolId,kind,termId,status,keyword,page,size,actor.getName()));
	}

	@GetMapping("/options") @PreAuthorize(VIEW)
	public ResultData<?> options(@RequestParam String schoolId,@RequestParam String type,
			@RequestParam(defaultValue="") String termId,@RequestParam(defaultValue="") String classId,
			@RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="0") int page,
			@RequestParam(defaultValue="10") int size,Principal actor) {
		return ok(service.options(schoolId,type,termId,classId,keyword,page,size,actor.getName()));
	}

	@GetMapping("/destination-summary") @PreAuthorize(VIEW)
	public ResultData<?> summary(@RequestParam String schoolId,@RequestParam String termId,Principal actor) {
		return ok(service.destinations(schoolId,termId,actor.getName()));
	}

	@PostMapping @PreAuthorize(MANAGE)
	public ResultData<?> submit(@Valid @RequestBody StudentSupportService.Command value,Principal actor) {
		return ok(service.submit(value,actor.getName()));
	}

	@PostMapping("/{id}/review") @PreAuthorize(REVIEW)
	public ResultData<?> review(@PathVariable String id,@Valid @RequestBody Decision value,Principal actor) {
		service.review(id,value.approved(),value.note(),actor.getName());
		return ok(true);
	}

	@PostMapping("/{id}/issue") @PreAuthorize(MANAGE)
	public ResultData<?> issue(@PathVariable String id,@Valid @RequestBody Issue value,Principal actor) {
		service.issue(id,value.certificateNo(),value.quantity(),actor.getName());
		return ok(true);
	}

	private static <T> ResultData<T> ok(T data) {
		return ResultData.<T>builder().code("200").msg("ok").data(data).build();
	}
}
