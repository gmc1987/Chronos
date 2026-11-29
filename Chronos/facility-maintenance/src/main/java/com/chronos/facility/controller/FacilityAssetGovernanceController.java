package com.chronos.facility.controller;

import com.chronos.commons.model.ResultData;
import com.chronos.commons.model.PageView;
import com.chronos.facility.service.FacilityAssetRegistryService;
import com.chronos.facility.service.FacilityAssetEditService;
import com.chronos.facility.service.FacilityAssetOwnershipService;
import com.chronos.facility.service.FacilityAssetOwnershipService.Kind;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import com.chronos.facility.service.FacilityAssetRegistryService.Filters;
import com.chronos.facility.service.FacilityAssetRegistryService.Selection;
import com.chronos.facility.service.FacilityGovernanceQueryService;
import com.chronos.facility.service.FacilityGovernanceQueryService.Ledger;
import java.io.IOException;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import com.chronos.facility.model.FacilityAsset;
import com.chronos.facility.model.FacilitySafetyIncident;
import com.chronos.facility.model.InventoryTransaction;
import com.chronos.facility.model.PreventiveMaintenancePlan;
import com.chronos.facility.service.FacilityAssetGovernanceService;
import com.chronos.facility.service.FacilityMaintenanceService;
import com.chronos.facility.service.FacilityAssetGovernanceService.AssetCommand;
import com.chronos.facility.service.FacilityAssetGovernanceService.IncidentCommand;
import com.chronos.facility.service.FacilityAssetGovernanceService.InventoryCommand;
import com.chronos.facility.service.FacilityAssetGovernanceService.PlanCommand;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;
import com.chronos.security.DirectoryDataScopeGuard;

@RestController
@RequestMapping("/admin/facility/governance")
public class FacilityAssetGovernanceController {
	private final FacilityAssetGovernanceService service;
	private final DirectoryDataScopeGuard dataScopes;
	private final FacilityMaintenanceService maintenance;
	private final FacilityAssetRegistryService registry;
	private final FacilityGovernanceQueryService queries;
	private final FacilityAssetOwnershipService ownership;
	private final FacilityAssetEditService editor;

	public FacilityAssetGovernanceController(FacilityAssetGovernanceService service, DirectoryDataScopeGuard dataScopes,
			FacilityMaintenanceService maintenance, FacilityAssetRegistryService registry, FacilityGovernanceQueryService queries, FacilityAssetOwnershipService ownership, FacilityAssetEditService editor) {
		this.service = service;
		this.dataScopes = dataScopes;
		this.maintenance = maintenance;
		this.registry = registry;
		this.queries = queries;
		this.ownership = ownership;
		this.editor = editor;
	}

	@GetMapping("/assets")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<List<FacilityAsset>> assets(@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		return ok(service.assets(dataScopes.resolveQueryOrganizations(authentication, organizationId)));
	}

	@GetMapping("/assets/page")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<PageView<FacilityAsset>> assetPage(@RequestParam(required = false) String organizationId,
			@RequestParam(required = false) String keyword, @RequestParam(required = false) String category,
			@RequestParam(required = false) String status, @RequestParam(required = false) String source,
			@RequestParam(defaultValue = "false") boolean eligibleOnly, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Authentication actor) {
		return ok(registry.page(new Filters(dataScopes.resolveOrganization(actor, organizationId), keyword, category, status, source, eligibleOnly), page, size));
	}

	@GetMapping("/assets/directory-options")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:asset:manage','facility:asset-lifecycle:review')")
	public ResultData<PageView<FacilityAssetOwnershipService.Option>> directoryOptions(@RequestParam String organizationId,
			@RequestParam Kind kind, @RequestParam(required = false) String departmentId,
			@RequestParam(required = false) String positionId, @RequestParam(required = false) String keyword,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Authentication actor) {
		String organization = dataScopes.resolveOrganization(actor, organizationId);
		return ok(ownership.options(organization, kind, departmentId, positionId, keyword, page, size));
	}

	@GetMapping("/assets/{id}/image")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResponseEntity<byte[]> assetImage(@PathVariable String id, Authentication actor) {
		return imageResponse(editor.image(id, actor));
	}

	@PostMapping(value = "/assets/{id}/edit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("hasAuthority('facility:asset:manage')")
	public ResultData<FacilityAsset> editWithImage(@PathVariable String id, @RequestPart("asset") AssetCommand asset,
			@RequestPart("image") MultipartFile image, Authentication actor) {
		return ok(editor.edit(id, asset, image, actor));
	}

	static ResponseEntity<byte[]> imageResponse(com.chronos.file.service.ManagedFileService.FileContent content) {
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(content.contentType()))
				.header("Cache-Control", "private, no-store").body(content.content());
	}

	@GetMapping("/assets/export")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public void exportAssets(@RequestParam(required = false) String organizationId, @RequestParam(required = false) String keyword,
			@RequestParam(required = false) String category, @RequestParam(required = false) String status,
			@RequestParam(required = false) String source, Authentication actor, HttpServletResponse response) throws IOException {
		var filter = new Filters(dataScopes.resolveOrganization(actor, organizationId), keyword, category, status, source, false);
		response.setContentType("text/csv;charset=UTF-8");
		response.setHeader("Content-Disposition", "attachment; filename=asset-register.csv");
		registry.export(filter, response.getOutputStream());
	}

	@PostMapping("/assets/print-cards")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<List<FacilityAssetRegistryService.Card>> printCards(@RequestParam String organizationId,
			@RequestBody Selection selection, Authentication actor) {
		return ok(registry.cards(dataScopes.resolveOrganization(actor, organizationId), selection));
	}

	@PostMapping("/assets/batch-delete")
	@PreAuthorize("hasAuthority('facility:asset:manage')")
	public ResultData<Integer> deleteAssets(@RequestParam String organizationId, @RequestBody Selection selection, Authentication actor) {
		return ok(registry.archive(dataScopes.resolveOrganization(actor, organizationId), selection, actor.getName()));
	}

	@PostMapping("/assets/batch-status")
	@PreAuthorize("hasAuthority('facility:asset:manage')")
	public ResultData<Integer> changeAssetStatus(@RequestParam String organizationId, @RequestBody Selection selection, Authentication actor) {
		return ok(registry.changeStatus(dataScopes.resolveOrganization(actor, organizationId), selection, actor.getName()));
	}

	@GetMapping("/preventive-plans/page")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<PageView<Map<String, Object>>> preventivePage(@RequestParam(required = false) String organizationId,
			@RequestParam(required = false) String keyword, @RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Authentication actor) {
		return ledgerPage(Ledger.MAINTENANCE, organizationId, keyword, status, page, size, actor);
	}

	@GetMapping("/inventory-transactions/page")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:material:view','facility:material:manage')")
	public ResultData<PageView<Map<String, Object>>> inventoryPage(@RequestParam(required = false) String organizationId,
			@RequestParam(required = false) String keyword, @RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Authentication actor) {
		return ledgerPage(Ledger.INVENTORY, organizationId, keyword, status, page, size, actor);
	}

	@GetMapping("/safety-incidents/page")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<PageView<Map<String, Object>>> incidentPage(@RequestParam(required = false) String organizationId,
			@RequestParam(required = false) String keyword, @RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, Authentication actor) {
		return ledgerPage(Ledger.INCIDENTS, organizationId, keyword, status, page, size, actor);
	}

	private ResultData<PageView<Map<String, Object>>> ledgerPage(Ledger ledger, String organizationId, String keyword,
			String status, int page, int size, Authentication actor) {
		return ok(queries.page(ledger, dataScopes.resolveOrganization(actor, organizationId), keyword, status, page, size));
	}

	@GetMapping("/assets/by-qr")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<FacilityAsset> assetByQr(@RequestParam String token,
			@RequestParam(required = false) String organizationId, Authentication authentication) {
		FacilityAsset value = service.assetByQr(token);
		dataScopes.requireOrganization(authentication, value.getOrganizationId());
		if (organizationId != null && !organizationId.equals(value.getOrganizationId())) {
			throw new IllegalArgumentException("资产不属于当前机构");
		}
		return ok(value);
	}

	@PostMapping("/assets")
	@PreAuthorize("hasAuthority('facility:asset:manage')")
	public ResultData<FacilityAsset> createAsset(@RequestBody AssetCommand command, Authentication authentication) {
		dataScopes.requireOrganization(authentication, command.organizationId());
		if (command.details() != null) {
			command.details().setImageFileId(null);
			command.details().setDepartmentId(null);
			command.details().setCustodianPositionId(null);
			command.details().setCustodianEmployeeId(null);
		}
		return ok(service.saveAsset(null, command));
	}

	@PutMapping("/assets/{id}")
	@PreAuthorize("hasAuthority('facility:asset:manage')")
	public ResultData<FacilityAsset> updateAsset(@PathVariable String id, @RequestBody AssetCommand command, Authentication authentication) {
		return ok(editor.edit(id, command, null, authentication));
	}

	@GetMapping("/preventive-plans")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<List<PreventiveMaintenancePlan>> plans(@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		return ok(service.plans(dataScopes.resolveQueryOrganizations(authentication, organizationId)));
	}

	@PostMapping("/preventive-plans")
	@PreAuthorize("hasAuthority('facility:asset:manage')")
	public ResultData<PreventiveMaintenancePlan> createPlan(@RequestBody PlanCommand command, Authentication authentication) {
		dataScopes.requireOrganization(authentication, service.assetOrganization(command.assetId()));
		return ok(service.createPlan(command));
	}

	@PostMapping("/preventive-plans/{id}/complete")
	@PreAuthorize("hasAuthority('facility:asset:manage')")
	public ResultData<PreventiveMaintenancePlan> completePlan(
			@PathVariable String id,
			@RequestBody NoteCommand command,
			Authentication authentication) {
		dataScopes.requireOrganization(authentication, service.planOrganization(id));
		return ok(service.completePlan(id, command.note(), authentication.getName()));
	}

	@GetMapping("/inventory-transactions")
	@PreAuthorize("@iamAuthorization.any(authentication,'facility:material:view','facility:material:manage')")
	public ResultData<List<InventoryTransaction>> transactions(@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		return ok(service.transactions(dataScopes.resolveQueryOrganizations(authentication, organizationId)));
	}

	@PostMapping("/inventory-transactions")
	@PreAuthorize("hasAuthority('facility:material:manage')")
	public ResultData<InventoryTransaction> adjustInventory(
			@RequestBody InventoryCommand command,
			Authentication authentication) {
		dataScopes.requireOrganization(authentication, service.materialOrganization(command.materialId()));
		return ok(service.adjustInventory(command, authentication.getName()));
	}

	@GetMapping("/safety-incidents")
	@PreAuthorize("hasAuthority('facility:asset:view')")
	public ResultData<List<FacilitySafetyIncident>> incidents(@RequestParam(required = false) String organizationId,
			Authentication authentication) {
		return ok(service.incidents(dataScopes.resolveQueryOrganizations(authentication, organizationId)));
	}

	@PostMapping("/safety-incidents")
	@PreAuthorize("hasAuthority('facility:safety:manage')")
	public ResultData<FacilitySafetyIncident> reportIncident(
			@RequestBody IncidentCommand command,
			Authentication authentication) {
		dataScopes.requireOrganization(authentication, command.organizationId());
		if ((org.springframework.util.StringUtils.hasText(command.assetId())
				&& !command.organizationId().equals(service.assetOrganization(command.assetId())))
				|| (org.springframework.util.StringUtils.hasText(command.repairOrderId())
				&& !command.organizationId().equals(maintenance.orderOrganization(command.repairOrderId())))) {
			throw new IllegalArgumentException("关联记录不属于当前机构");
		}
		return ok(service.reportIncident(command, authentication.getName()));
	}

	@PostMapping("/safety-incidents/{id}/close")
	@PreAuthorize("hasAuthority('facility:safety:manage')")
	public ResultData<FacilitySafetyIncident> closeIncident(
			@PathVariable String id,
			@RequestBody NoteCommand command,
			Authentication authentication) {
		dataScopes.requireOrganization(authentication, service.incidentOrganization(id));
		return ok(service.closeIncident(id, command.note(), authentication.getName()));
	}

	private <T> ResultData<T> ok(T data) {
		return ResultData.<T>builder().code("200").msg("ok").data(data).build();
	}

	public record NoteCommand(String note) {
	}
}
