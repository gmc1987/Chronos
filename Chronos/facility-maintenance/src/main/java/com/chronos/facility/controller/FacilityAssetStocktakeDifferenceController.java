package com.chronos.facility.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.facility.service.FacilityAssetStocktakeDifferenceService;
import com.chronos.facility.service.FacilityAssetStocktakeDifferenceService.Closure;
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
@RequestMapping("/admin/facility/asset-stocktake-differences")
public class FacilityAssetStocktakeDifferenceController {
	private static final String READ = "@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')";
	private static final String MANAGE = "@iamAuthorization.has(authentication,'facility:asset:manage')";
	private final FacilityAssetStocktakeDifferenceService service;

	public FacilityAssetStocktakeDifferenceController(FacilityAssetStocktakeDifferenceService service) {
		this.service = service;
	}

	public record Repair(String note) {}

	@GetMapping
	@PreAuthorize(READ)
	public ResultData<?> page(@RequestParam(required=false) String organizationId,@RequestParam(required=false) String stocktakeId,
			@RequestParam(required=false) String keyword,@RequestParam(required=false) String result,@RequestParam(required=false) String status,
			@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,Authentication actor) {
		return ok(service.page(organizationId,stocktakeId,keyword,result,status,page,size,actor));
	}

	@GetMapping("/{id}")
	@PreAuthorize(READ)
	public ResultData<?> detail(@PathVariable String id,Authentication actor) {
		return ok(service.detail(id,actor));
	}

	@GetMapping("/{id}/history")
	@PreAuthorize(READ)
	public ResultData<?> history(@PathVariable String id,@RequestParam(required=false) String keyword,
			@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,Authentication actor) {
		return ok(service.history(id,keyword,page,size,actor));
	}

	@PostMapping("/{id}/repair")
	@PreAuthorize(MANAGE)
	public ResultData<?> repair(@PathVariable String id,@RequestBody Repair command,Authentication actor) {
		return ok(service.repair(id,command.note(),actor));
	}

	@PostMapping("/{id}/resolve")
	@PreAuthorize(MANAGE)
	public ResultData<?> resolve(@PathVariable String id,@RequestBody Closure command,Authentication actor) {
		service.resolve(id,command,actor);
		return ok(true);
	}

	private static <T> ResultData<T> ok(T value) {
		return ResultData.<T>builder().code("200").msg("ok").data(value).build();
	}
}
