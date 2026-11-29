package com.chronos.facility.service;

import com.chronos.Idao.IDictRepository;
import com.chronos.facility.dao.FacilityAssetRepository;
import com.chronos.facility.dao.FacilitySafetyIncidentRepository;
import com.chronos.facility.dao.InventoryTransactionRepository;
import com.chronos.facility.dao.MaintenanceMaterialRepository;
import com.chronos.facility.dao.PreventiveMaintenancePlanRepository;
import com.chronos.facility.model.FacilityAsset;
import com.chronos.facility.model.FacilityAssetDetails;
import com.chronos.facility.model.FacilitySafetyIncident;
import com.chronos.facility.model.InventoryTransaction;
import com.chronos.facility.model.MaintenanceMaterial;
import com.chronos.facility.model.PreventiveMaintenancePlan;
import com.chronos.service.iService.IAuditLogService;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 资产、预防性保养、库存流水与后勤安全事件的生产状态机。 */
@Service
public class FacilityAssetGovernanceService {
	private static final Set<String> ASSET_STATES = Set.of("IN_SERVICE", "OUT_OF_SERVICE", "UNDER_REPAIR", "RETIRED");

	private final FacilityAssetRepository assets;
	private final PreventiveMaintenancePlanRepository plans;
	private final InventoryTransactionRepository transactions;
	private final FacilitySafetyIncidentRepository incidents;
	private final MaintenanceMaterialRepository materials;
	private final IAuditLogService audit;
	private final IDictRepository dictionaries;
	private final Validator validator;
	private final FacilityAssetOwnershipService locations;

	public FacilityAssetGovernanceService(
			FacilityAssetRepository assets,
			PreventiveMaintenancePlanRepository plans,
			InventoryTransactionRepository transactions,
			FacilitySafetyIncidentRepository incidents,
			MaintenanceMaterialRepository materials,
			IAuditLogService audit, IDictRepository dictionaries, Validator validator, FacilityAssetOwnershipService locations) {
		this.assets = assets;
		this.plans = plans;
		this.transactions = transactions;
		this.incidents = incidents;
		this.materials = materials;
		this.audit = audit;
		this.dictionaries = dictionaries;
		this.validator = validator;
		this.locations = locations;
	}

	@Transactional(readOnly = true)
	public List<FacilityAsset> assets() {
		return assets.findAllByOrderByAssetCode();
	}

	@Transactional(readOnly = true)
	public List<FacilityAsset> assets(java.util.Collection<String> organizationIds) {
		return organizationIds == null ? assets() : assets.findByOrganizationIdInOrderByAssetCode(organizationIds);
	}

	public String assetOrganization(String id) {
		return assets.findById(id).orElseThrow(() -> new IllegalArgumentException("资产不存在")).getOrganizationId();
	}

	public String planOrganization(String id) {
		return assetOrganization(plans.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("保养计划不存在")).getAssetId());
	}

	public String materialOrganization(String id) {
		return materials.findById(id).orElseThrow(() -> new IllegalArgumentException("维修物料不存在")).getOrganizationId();
	}

	public String incidentOrganization(String id) {
		return incidents.findById(id).orElseThrow(() -> new IllegalArgumentException("后勤安全事件不存在")).getOrganizationId();
	}

	@Transactional(readOnly = true)
	public FacilityAsset assetByQr(String token) {
		return assets.findByQrToken(token)
				.orElseThrow(() -> new IllegalArgumentException("资产二维码无效"));
	}

	@Transactional
	public FacilityAsset saveAsset(String id, AssetCommand command) {
		require(command != null, "资产信息不能为空");
		FacilityAsset value = id == null ? new FacilityAsset() : assets.findById(id)
				.orElseThrow(() -> new IllegalArgumentException("资产不存在"));
		if (id != null && command.rowVersion() != null && !command.rowVersion().equals(value.getRowVersion())) {
			throw new IllegalStateException("资产已被修改，请刷新后再编辑");
		}
		if (assets.assetCodeReserved(text(command.assetCode(), "资产编码不能为空"), id)) {
			throw new IllegalStateException("资产编码已存在");
		}
		value.setAssetCode(text(command.assetCode(), "资产编码不能为空"));
		value.setAssetName(text(command.assetName(), "资产名称不能为空"));
		AssetCommand normalized = normalizeAsset(command, id == null ? null : value);
		value.setCategory(normalized.category());
		value.setSerialNumber(trim(command.serialNumber()));
		String organizationId = trim(command.organizationId());
		if (id == null && organizationId == null) throw new IllegalArgumentException("资产所属机构不能为空");
		if (id == null) value.setOrganizationId(organizationId);
		var details = normalized.details() == null ? value.getDetails() : normalized.details();
		var previous = value.getDetails();
		if (id != null && previous != null && details != null && details.getVenueId() == null) {
			details.setVenueId(previous.getVenueId());
			if (details.getLocationRemark() == null) {
				details.setLocationRemark(previous.getLocationRemark());
			}
		}
		String previousVenue = previous == null ? null : previous.getVenueId();
		String location = resolveLocation(value.getOrganizationId(), command.location(), details, previousVenue);
		value.setLocation(location);
		value.setPurchaseDate(command.purchaseDate());
		value.setWarrantyExpiry(command.warrantyExpiry());
		value.setStatus(normalized.status());
		value.setSource(normalized.source());
		if (details != null) value.setDetails(details);
		if (value.getQrToken() == null) {
			value.setQrToken(UUID.randomUUID().toString().replace("-", ""));
		}
		return assets.save(value);
	}

	String resolveLocation(String organization, String legacyLocation, FacilityAssetDetails details, String previousVenue) {
		if (details != null && trim(details.getVenueId()) != null) {
			String id = details.getVenueId().strip();
			var option = locations.venue(organization, id, !id.equals(previousVenue))
					.orElseThrow(() -> new IllegalArgumentException("所选场地未启用或不属于当前机构"));
			details.setVenueId(option.id());
			return option.name();
		}
		if (details != null) details.setVenueId(null);
		String location = text(legacyLocation, "请选择存放场地或提供原存放地点");
		require(location.length() <= 600, "存放地点过长");
		return location;
	}

	AssetCommand normalizeAsset(AssetCommand command, FacilityAsset current) {
		if (command.details() != null && !validator.validate(command.details()).isEmpty()) {
			throw new IllegalArgumentException("请检查资产档案字段长度、金额和年限");
		}
		String status = dictValue("FACILITY_ASSET_STATUS", command.status(),
				current == null ? "IN_SERVICE" : current.getStatus(), "资产状态");
		// Keep lifecycle transitions in sync with the database state constraint.
		require(ASSET_STATES.contains(status), "资产状态不受当前业务流程支持");
		return new AssetCommand(command.assetCode(), command.assetName(),
				dictValue("FACILITY_ASSET_TYPE", command.category(), current == null ? null : current.getCategory(), "资产类型"),
				command.serialNumber(), command.organizationId(), command.location(), command.purchaseDate(),
				command.warrantyExpiry(), status,
				dictValue("FACILITY_ASSET_SOURCE", command.source(), current == null ? "UNKNOWN" : current.getSource(), "资产来源"),
				command.details());
	}

	String validateAssetStatus(String input) {
		String status = dictValue("FACILITY_ASSET_STATUS", input, null, "资产状态");
		require(ASSET_STATES.contains(status), "资产状态不受当前业务流程支持");
		return status;
	}

	private String dictValue(String dictCode, String value, String fallback, String label) {
		String code = value == null || value.isBlank() ? fallback : value.trim();
		if (code == null || !code.matches("[A-Z][A-Z0-9_]{0,63}")) {
			throw new IllegalArgumentException("请选择有效的" + label);
		}
		if (dictionaries.findByDictCode(dictCode).stream().noneMatch(item -> item.getParentId() != null
				&& Integer.valueOf(1).equals(item.getStatus()) && code.equals(item.getDictValue()))) {
			throw new IllegalArgumentException(label + "字典值不存在或已停用");
		}
		return code;
	}

	@Transactional(readOnly = true)
	public List<PreventiveMaintenancePlan> plans() {
		return plans.findAllByOrderByNextDueDate();
	}

	@Transactional(readOnly = true)
	public List<PreventiveMaintenancePlan> plans(java.util.Collection<String> organizationIds) {
		if (organizationIds == null) return plans();
		return organizationIds.isEmpty() ? List.of() : plans.findScopedPlans(organizationIds);
	}

	@Transactional
	public PreventiveMaintenancePlan createPlan(PlanCommand command) {
		FacilityAsset asset = assets.findActiveForUpdate(command.assetId())
				.orElseThrow(() -> new IllegalArgumentException("资产不存在"));
		if (command.intervalDays() == null || command.intervalDays() < 1) {
			throw new IllegalArgumentException("保养周期必须大于零");
		}
		PreventiveMaintenancePlan value = new PreventiveMaintenancePlan();
		value.setAssetId(asset.getId());
		value.setPlanName(text(command.planName(), "计划名称不能为空"));
		value.setIntervalDays(command.intervalDays());
		value.setNextDueDate(command.nextDueDate() == null ? LocalDate.now() : command.nextDueDate());
		value.setAssignedUsername(trim(command.assignedUsername()));
		value.setChecklist(text(command.checklist(), "保养检查清单不能为空"));
		asset.setNextMaintenanceDate(value.getNextDueDate());
		assets.save(asset);
		return plans.save(value);
	}

	@Transactional
	public PreventiveMaintenancePlan completePlan(String id, String note, String actor) {
		PreventiveMaintenancePlan value = plans.findForUpdate(id)
				.orElseThrow(() -> new IllegalArgumentException("保养计划不存在"));
		if (!Set.of("ACTIVE", "OVERDUE").contains(value.getStatus())) {
			throw new IllegalStateException("当前保养计划不可执行");
		}
		value.setLastCompletedAt(LocalDateTime.now());
		value.setLastCompletedBy(actor);
		value.setCompletionNote(text(note, "保养完成说明不能为空"));
		value.setNextDueDate(LocalDate.now().plusDays(value.getIntervalDays()));
		value.setStatus("ACTIVE");
		FacilityAsset asset = assets.findById(value.getAssetId()).orElseThrow();
		asset.setNextMaintenanceDate(value.getNextDueDate());
		assets.save(asset);
		audit.log(actor, "FACILITY_PREVENTIVE_COMPLETE", "planId=" + id);
		return plans.save(value);
	}

	@Transactional(readOnly = true)
	public List<InventoryTransaction> transactions() {
		return transactions.findAllByOrderByCreateTimeDesc();
	}

	@Transactional(readOnly = true)
	public List<InventoryTransaction> transactions(java.util.Collection<String> organizationIds) {
		if (organizationIds == null) return transactions();
		return organizationIds.isEmpty() ? List.of() : transactions.findScopedTransactions(organizationIds);
	}

	@Transactional
	public InventoryTransaction adjustInventory(InventoryCommand command, String actor) {
		require(command != null, "库存流水不能为空");
		String key = text(command.idempotencyKey(), "幂等键不能为空");
		return transactions.findByIdempotencyKey(key).orElseGet(() -> {
			MaintenanceMaterial material = materials.findById(command.materialId())
					.orElseThrow(() -> new IllegalArgumentException("维修物料不存在"));
			String type = enumValue(command.transactionType(), Set.of("IN", "OUT", "RETURN", "ADJUST"), null, "库存流水类型无效");
			BigDecimal quantity = command.quantity();
			if (quantity == null || quantity.signum() == 0) {
				throw new IllegalArgumentException("库存变动数量不能为零");
			}
			if (Set.of("IN", "RETURN").contains(type) && quantity.signum() < 0) quantity = quantity.negate();
			if ("OUT".equals(type) && quantity.signum() > 0) quantity = quantity.negate();
			BigDecimal before = material.getStockQuantity();
			BigDecimal after = before.add(quantity);
			if (after.signum() < 0 || after.compareTo(material.getReservedQuantity()) < 0) {
				throw new IllegalStateException("库存调整后数量不足以覆盖已预留库存");
			}
			material.setStockQuantity(after);
			materials.save(material);
			InventoryTransaction value = new InventoryTransaction();
			value.setMaterialId(material.getId());
			value.setTransactionType(type);
			value.setQuantity(quantity);
			value.setBeforeQuantity(before);
			value.setAfterQuantity(after);
			value.setReferenceType(trim(command.referenceType()));
			value.setReferenceId(trim(command.referenceId()));
			value.setOperatorUsername(actor);
			value.setReason(text(command.reason(), "库存变动原因不能为空"));
			value.setIdempotencyKey(key);
			return transactions.save(value);
		});
	}

	@Transactional(readOnly = true)
	public List<FacilitySafetyIncident> incidents() {
		return incidents.findAllByOrderByOccurredAtDesc();
	}

	@Transactional(readOnly = true)
	public List<FacilitySafetyIncident> incidents(java.util.Collection<String> organizationIds) {
		if (organizationIds == null) return incidents();
		return organizationIds.isEmpty() ? List.of() : incidents.findScopedIncidents(organizationIds);
	}

	@Transactional
	public FacilitySafetyIncident reportIncident(IncidentCommand command, String actor) {
		String severity = enumValue(command.severity(), Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL"), null, "安全事件等级无效");
		String assetId = trim(command.assetId());
		if (assetId != null) {
			var asset = assets.findActiveForUpdate(assetId).orElseThrow(() -> new IllegalArgumentException("资产不存在或已删除"));
			if (!java.util.Objects.equals(command.organizationId(), asset.getOrganizationId())) {
				throw new AccessDeniedException("资产不属于当前机构");
			}
		}
		FacilitySafetyIncident value = new FacilitySafetyIncident();
		value.setOrganizationId(command.organizationId());
		value.setRepairOrderId(trim(command.repairOrderId()));
		value.setAssetId(assetId);
		value.setOccurredAt(command.occurredAt() == null ? LocalDateTime.now() : command.occurredAt());
		value.setSeverity(severity);
		value.setDescription(text(command.description(), "安全事件描述不能为空"));
		value.setEmergencyAction(text(command.emergencyAction(), "应急处置不能为空"));
		value.setStatus(Set.of("HIGH", "CRITICAL").contains(severity) ? "INVESTIGATING" : "REPORTED");
		value.setReportedBy(actor);
		audit.log(actor, "FACILITY_SAFETY_REPORT", "severity=" + severity);
		return incidents.save(value);
	}

	@Transactional
	public FacilitySafetyIncident closeIncident(String id, String comment, String actor) {
		FacilitySafetyIncident value = incidents.findForUpdate(id)
				.orElseThrow(() -> new IllegalArgumentException("后勤安全事件不存在"));
		if ("CLOSED".equals(value.getStatus())) return value;
		if (actor.equals(value.getReportedBy())) {
			throw new AccessDeniedException("安全事件上报人不能独立关闭自己上报的事件");
		}
		value.setClosureComment(text(comment, "结案说明不能为空"));
		value.setClosedBy(actor);
		value.setClosedAt(LocalDateTime.now());
		value.setStatus("CLOSED");
		return incidents.save(value);
	}

	private String text(String value, String message) {
		if (value == null || value.isBlank()) throw new IllegalArgumentException(message);
		return value.trim();
	}

	private String trim(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	private String enumValue(String value, Set<String> allowed, String defaultValue, String message) {
		String normalized = value == null || value.isBlank() ? defaultValue : value.trim().toUpperCase(Locale.ROOT);
		if (normalized == null || !allowed.contains(normalized)) throw new IllegalArgumentException(message);
		return normalized;
	}

	private void require(boolean condition, String message) {
		if (!condition) throw new IllegalArgumentException(message);
	}

	public record AssetCommand(String assetCode, String assetName, String category, String serialNumber,
			String organizationId, String location, LocalDate purchaseDate, LocalDate warrantyExpiry, String status,
			String source, FacilityAssetDetails details, Long rowVersion) {
		public AssetCommand(String assetCode, String assetName, String category, String serialNumber, String organizationId,
				String location, LocalDate purchaseDate, LocalDate warrantyExpiry, String status, String source, FacilityAssetDetails details) {
			this(assetCode, assetName, category, serialNumber, organizationId, location, purchaseDate, warrantyExpiry, status, source, details, null);
		}
		public AssetCommand(String assetCode, String assetName, String category, String serialNumber, String organizationId,
				String location, LocalDate purchaseDate, LocalDate warrantyExpiry, String status) {
			this(assetCode, assetName, category, serialNumber, organizationId, location, purchaseDate, warrantyExpiry, status, null, null);
		}
	}
	public record PlanCommand(String assetId, String planName, Integer intervalDays, LocalDate nextDueDate,
			String assignedUsername, String checklist) {
	}
	public record InventoryCommand(String materialId, String transactionType, BigDecimal quantity,
			String referenceType, String referenceId, String reason, String idempotencyKey) {
	}
	public record IncidentCommand(String repairOrderId, String assetId, LocalDateTime occurredAt,
			String severity, String description, String emergencyAction, String organizationId) {
	}
}
