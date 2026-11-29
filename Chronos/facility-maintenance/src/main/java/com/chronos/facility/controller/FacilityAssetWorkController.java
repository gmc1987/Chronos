package com.chronos.facility.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.facility.service.FacilityAssetIssueService;
import com.chronos.facility.service.FacilityAssetMaintenanceOrderService;
import com.chronos.facility.service.FacilityAssetMaintenanceOrderService.Create;
import com.chronos.facility.service.FacilityAssetMaintenanceOrderService.Decision;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class FacilityAssetWorkController {
	private static final String ADMIN = "/admin/facility/asset-maintenance";
	private static final String TECH = "/portal/facility/asset-maintenance";
	private static final String ISSUES = "/portal/facility/asset-issues";
	private static final String READ = "@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage')";
	private static final String MANAGE = "@iamAuthorization.has(authentication,'facility:asset:manage')";
	private final FacilityAssetMaintenanceOrderService maintenance;
	private final FacilityAssetIssueService issues;

	public FacilityAssetWorkController(FacilityAssetMaintenanceOrderService maintenance, FacilityAssetIssueService issues) {
		this.maintenance = maintenance;
		this.issues = issues;
	}

	public record Assignment(String employeeId) {}
	public record Reason(String note) {}

	@GetMapping(ADMIN)
	@PreAuthorize(READ)
	public ResultData<?> orders(@RequestParam(required=false) String organizationId, @RequestParam(required=false) String assetId,
			@RequestParam(required=false) String keyword, @RequestParam(required=false) String status,
			@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="10") int size, Authentication actor) {
		return ok(maintenance.page(organizationId,assetId,keyword,status,page,size,actor,true));
	}

	@PostMapping(ADMIN)
	@PreAuthorize(MANAGE)
	public ResultData<?> create(@RequestBody Create command, Authentication actor) {
		return ok(maintenance.create(command,actor));
	}

	@GetMapping(ADMIN + "/{id}")
	@PreAuthorize(READ)
	public ResultData<?> adminDetail(@PathVariable String id, Authentication actor) {
		return ok(maintenance.detail(id,actor,true));
	}

	@GetMapping(ADMIN + "/{id}/history")
	@PreAuthorize(READ)
	public ResultData<?> adminHistory(@PathVariable String id, @RequestParam(required=false) String keyword,
			@RequestParam(required=false) String status, @RequestParam(defaultValue="0") int page,
			@RequestParam(defaultValue="10") int size, Authentication actor) {
		return ok(maintenance.history(id,keyword,status,page,size,actor,true));
	}

	@GetMapping(ADMIN + "/{id}/photos/{fileId}")
	@PreAuthorize(READ)
	public ResponseEntity<byte[]> adminPhoto(@PathVariable String id,@PathVariable String fileId,Authentication actor) {
		return FacilityAssetGovernanceController.imageResponse(maintenance.photo(id,fileId,actor,true));
	}

	@PostMapping(ADMIN + "/{id}/assign")
	@PreAuthorize(MANAGE)
	public ResultData<?> assign(@PathVariable String id, @RequestBody Assignment command, Authentication actor) {
		maintenance.assign(id,command.employeeId(),actor);
		return ok(true);
	}

	@PostMapping(ADMIN + "/{id}/accept")
	@PreAuthorize(MANAGE)
	public ResultData<?> accept(@PathVariable String id,@RequestBody Decision command, Authentication actor) {
		maintenance.decide(id,true,command,actor);
		return ok(true);
	}

	@PostMapping(ADMIN + "/{id}/rework")
	@PreAuthorize(MANAGE)
	public ResultData<?> rework(@PathVariable String id,@RequestBody Decision command, Authentication actor) {
		maintenance.decide(id,false,command,actor);
		return ok(true);
	}

	@PostMapping(ADMIN + "/{id}/cancel")
	@PreAuthorize(MANAGE)
	public ResultData<?> cancel(@PathVariable String id,@RequestBody Reason command, Authentication actor) {
		maintenance.cancel(id,command.note(),actor);
		return ok(true);
	}

	@GetMapping(TECH)
	@PreAuthorize("isAuthenticated()")
	public ResultData<?> myOrders(@RequestParam(required=false) String keyword,@RequestParam(required=false) String status,
			@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,Authentication actor) {
		return ok(maintenance.page(null,null,keyword,status,page,size,actor,false));
	}

	@GetMapping(TECH + "/{id}")
	@PreAuthorize("isAuthenticated()")
	public ResultData<?> techDetail(@PathVariable String id,Authentication actor) {
		return ok(maintenance.detail(id,actor,false));
	}

	@GetMapping(TECH + "/{id}/history")
	@PreAuthorize("isAuthenticated()")
	public ResultData<?> techHistory(@PathVariable String id,@RequestParam(required=false) String keyword,
			@RequestParam(required=false) String status,@RequestParam(defaultValue="0") int page,
			@RequestParam(defaultValue="10") int size,Authentication actor) {
		return ok(maintenance.history(id,keyword,status,page,size,actor,false));
	}

	@GetMapping(TECH + "/{id}/photos/{fileId}")
	@PreAuthorize("isAuthenticated()")
	public ResponseEntity<byte[]> techPhoto(@PathVariable String id,@PathVariable String fileId,Authentication actor) {
		return FacilityAssetGovernanceController.imageResponse(maintenance.photo(id,fileId,actor,false));
	}

	@PostMapping(TECH + "/{id}/start")
	@PreAuthorize("isAuthenticated()")
	public ResultData<?> start(@PathVariable String id,Authentication actor) {
		maintenance.start(id,actor);
		return ok(true);
	}

	@PostMapping(value=TECH + "/{id}/finish", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("isAuthenticated()")
	public ResultData<?> finish(@PathVariable String id,@RequestPart("note") String note,
			@RequestPart("photo") MultipartFile photo,Authentication actor) {
		maintenance.finish(id,note,photo,actor);
		return ok(true);
	}

	@GetMapping(ISSUES)
	@PreAuthorize("isAuthenticated()")
	public ResultData<?> myIssues(@RequestParam(required=false) String keyword,@RequestParam(required=false) String status,
			@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,Authentication actor) {
		return ok(issues.mine(keyword,status,page,size,actor));
	}

	@PostMapping(ISSUES + "/{id}/receipt")
	@PreAuthorize("isAuthenticated()")
	public ResultData<?> receipt(@PathVariable String id, Authentication actor) {
		issues.receive(id,actor);
		return ok(true);
	}

	private static <T> ResultData<T> ok(T value) {
		return ResultData.<T>builder().code("200").msg("ok").data(value).build();
	}
}
