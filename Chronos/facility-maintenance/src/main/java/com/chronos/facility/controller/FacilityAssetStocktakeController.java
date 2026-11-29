package com.chronos.facility.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.facility.service.FacilityAssetStocktakeService;
import com.chronos.facility.service.FacilityAssetStocktakeService.Observation;
import com.chronos.facility.service.FacilityAssetStocktakeService.Publish;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FacilityAssetStocktakeController {
	private static final String ADMIN = "/admin/facility/asset-stocktakes";
	private static final String PORTAL = "/portal/facility/asset-stocktakes";
	private static final String MANAGE = "@iamAuthorization.has(authentication,'facility:asset:manage')";
	private static final String REVIEW = "@iamAuthorization.has(authentication,'facility:asset-lifecycle:review')";
	private static final String READ = "@iamAuthorization.any(authentication,'facility:asset:view','facility:asset:manage','facility:asset-lifecycle:review')";
	private final FacilityAssetStocktakeService service;

	public FacilityAssetStocktakeController(FacilityAssetStocktakeService service) {
		this.service = service;
	}

	@PostMapping(ADMIN)
	@PreAuthorize(REVIEW)
	public ResultData<?> publish(@RequestBody Publish command, Authentication authentication) {
		return ok(service.publish(command, authentication));
	}

	@GetMapping(ADMIN)
	@PreAuthorize(READ)
	public ResultData<?> tasks(@RequestParam(required = false) String organizationId, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Authentication authentication) {
		return ok(service.tasks(organizationId, keyword, status, page, size, authentication));
	}

	@GetMapping(ADMIN + "/{id}/groups")
	@PreAuthorize(READ)
	public ResultData<?> taskGroups(@PathVariable String id, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Authentication authentication) {
		return ok(service.groups(id, keyword, status, page, size, authentication, true));
	}

	@GetMapping(ADMIN + "/groups/{id}/items")
	@PreAuthorize(READ)
	public ResultData<?> groupItems(@PathVariable String id, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Authentication authentication) {
		return ok(service.items(id, keyword, status, page, size, authentication, true));
	}

	@GetMapping(PORTAL + "/groups")
	@PreAuthorize(MANAGE)
	public ResultData<?> myGroups(@RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Authentication authentication) {
		return ok(service.groups(null, keyword, status, page, size, authentication, false));
	}

	@GetMapping(PORTAL + "/groups/{id}")
	@PreAuthorize(MANAGE)
	public ResultData<Map<String, Object>> myGroup(@PathVariable String id, Authentication authentication) {
		return ok(service.groupDetail(id, authentication, false));
	}

	@GetMapping(PORTAL + "/groups/{id}/items")
	@PreAuthorize(MANAGE)
	public ResultData<?> myItems(@PathVariable String id, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Authentication authentication) {
		return ok(service.items(id, keyword, status, page, size, authentication, false));
	}

	@PostMapping(PORTAL + "/groups/{id}/claim")
	@PreAuthorize(MANAGE)
	public ResultData<?> claim(@PathVariable String id, Authentication authentication) {
		service.claim(id, authentication);
		return ok(true);
	}

	public record Scan(String qrToken) {}

	@PostMapping(PORTAL + "/groups/{id}/scan")
	@PreAuthorize(MANAGE)
	public ResultData<Map<String, Object>> scan(@PathVariable String id, @RequestBody Scan command, Authentication authentication) {
		return ok(service.scan(id, command.qrToken(), authentication));
	}

	@PostMapping(PORTAL + "/groups/{id}/observations")
	@PreAuthorize(MANAGE)
	public ResultData<?> observe(@PathVariable String id, @RequestBody Observation command, Authentication authentication) {
		service.observe(id, command, authentication);
		return ok(true);
	}

	@PostMapping(PORTAL + "/groups/{id}/submit")
	@PreAuthorize(MANAGE)
	public ResultData<?> submit(@PathVariable String id, Authentication authentication) {
		return ok(service.submit(id, authentication));
	}

	@GetMapping(PORTAL + "/reviews/{id}")
	@PreAuthorize(READ)
	public ResultData<?> review(@PathVariable String id, Authentication authentication) {
		return ok(service.reviewDetail(id, authentication.getName()));
	}

	@GetMapping(PORTAL + "/reviews/{id}/items")
	@PreAuthorize(READ)
	public ResultData<?> reviewItems(@PathVariable String id, @RequestParam(defaultValue = "") String keyword,
			@RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size, Authentication authentication) {
		return ok(service.reviewItems(id, keyword, status, page, size, authentication.getName()));
	}

	private static <T> ResultData<T> ok(T value) {
		return ResultData.<T>builder().code("200").msg("ok").data(value).build();
	}
}
