package com.chronos.facility.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.commons.model.PageView;
import com.chronos.facility.service.FacilityAssetLifecycleService;
import com.chronos.facility.service.FacilityAssetImportService;
import com.chronos.facility.service.FacilityAssetImportService.Preview;
import com.chronos.facility.service.FacilityAssetLifecycleService.Request;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/facility/asset-lifecycle")
public class FacilityAssetLifecycleController {
	private final FacilityAssetLifecycleService service;
	private final FacilityAssetImportService assetImports;
	private final com.chronos.facility.service.FacilityAssetIssueService issues;

	public FacilityAssetLifecycleController(FacilityAssetLifecycleService service, FacilityAssetImportService assetImports,
			com.chronos.facility.service.FacilityAssetIssueService issues) {
		this.service = service;
		this.assetImports = assetImports;
		this.issues = issues;
	}

	@GetMapping
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<List<Map<String, Object>>> list(@RequestParam(required = false) String organizationId,
			@RequestParam(defaultValue = "0") int offset, @RequestParam(defaultValue = "10") int limit,
			Authentication authentication) {
		return ok(service.list(organizationId, offset, limit, authentication));
	}

	@GetMapping("/page")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<PageView<Map<String, Object>>> page(@RequestParam(required = false) String organizationId,
			@RequestParam(required = false) String keyword, @RequestParam(required = false) String operation,
			@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Authentication authentication) {
		return ok(service.page(organizationId, keyword, operation, status, page, size, authentication));
	}

	@GetMapping("/{id}")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<Map<String, Object>> detail(@PathVariable String id, Authentication authentication) {
		return ok(service.detail(id, authentication));
	}

	@GetMapping("/{id}/images/{fileId}")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')")
	public org.springframework.http.ResponseEntity<byte[]> requestImage(@PathVariable String id, @PathVariable String fileId,
			Authentication authentication) {
		return FacilityAssetGovernanceController.imageResponse(service.image(id, fileId, authentication));
	}

	@PostMapping
	@PreAuthorize("@iamAuthorization.has(authentication,'facility:asset:manage')")
	public ResultData<String> submit(@RequestBody Request request, Authentication authentication) {
		return ok(service.submit(request, authentication));
	}

	@PostMapping("/{id}/handover")
	@PreAuthorize("@iamAuthorization.has(authentication,'facility:asset:manage')")
	public ResultData<Boolean> handover(@PathVariable String id, Authentication actor) {
		issues.handover(id, actor);
		return ok(true);
	}

	@PostMapping("/{id}/cancel-issue")
	@PreAuthorize("@iamAuthorization.has(authentication,'facility:asset:manage')")
	public ResultData<Boolean> cancelIssue(@PathVariable String id, Authentication actor) {
		issues.cancel(id, actor);
		return ok(true);
	}

	@PostMapping(value = "/imports/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("@iamAuthorization.has(authentication,'facility:asset:manage')")
	public ResultData<Preview> previewImport(@RequestParam String organizationId, @RequestParam MultipartFile file,
			Authentication authentication) {
		return ok(assetImports.preview(organizationId, file, authentication));
	}

	@PostMapping("/{id}/decisions")
	@PreAuthorize("@iamAuthorization.has(authentication,'facility:asset-lifecycle:review')")
	public ResultData<Boolean> decide(@PathVariable String id) {
		throw new IllegalStateException("请在流程中心的待办中审批资产申请");
	}

	private static <T> ResultData<T> ok(T data) {
		return ResultData.<T>builder().code("200").msg("操作成功").data(data).build();
	}
}
