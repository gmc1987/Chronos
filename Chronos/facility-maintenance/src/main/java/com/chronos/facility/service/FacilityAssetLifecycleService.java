package com.chronos.facility.service;

import com.chronos.commons.model.PageView;
import com.chronos.facility.dao.FacilityAssetRepository;
import com.chronos.facility.service.FacilityAssetGovernanceService.AssetCommand;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.workflow.WorkflowService;
import com.chronos.workflow.WorkflowNotificationService;
import com.chronos.workflow.event.WorkflowStartedEvent;
import com.chronos.workflow.event.WorkflowTaskApprovalEvent;
import com.chronos.workflow.event.WorkflowCompletedEvent;
import com.chronos.workflow.event.WorkflowRejectedEvent;
import com.chronos.workflow.event.WorkflowClosedEvent;
import org.springframework.context.event.EventListener;
import com.chronos.service.iService.IAuditLogService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FacilityAssetLifecycleService {
	private static final Set<String> OPERATIONS = Set.of("ACQUIRE", "TRANSFER", "RETIRE", FacilityAssetIssueService.ISSUE);
	private static final String ACQUIRE = "ACQUIRE";
	private static final String PENDING_REVIEW = "PENDING_REVIEW";
	static final int MAX_ACQUISITION_ROWS = 500;
	private final JdbcTemplate jdbc;
	private final ObjectMapper mapper;
	private final DirectoryDataScopeGuard scope;
	private final FacilityAssetRepository assets;
	private final FacilityAssetGovernanceService governance;
	private final FacilityAssetOwnershipService ownership;
	private final IAuditLogService audit;
	private final FacilityAssetImageService images;
	private final WorkflowService workflows;
	private final WorkflowNotificationService notifications;
	private final FacilityAssetWorkflowAccess workflowAccess;
	private final FacilityAssetIssueService issues;
	private final FacilityAssetOperationGuard operations;

	public FacilityAssetLifecycleService(JdbcTemplate jdbc, ObjectMapper mapper, DirectoryDataScopeGuard scope,
			FacilityAssetRepository assets, FacilityAssetGovernanceService governance, FacilityAssetOwnershipService ownership,
			IAuditLogService audit, FacilityAssetImageService images,
			WorkflowService workflows, WorkflowNotificationService notifications, FacilityAssetWorkflowAccess workflowAccess,
			FacilityAssetIssueService issues, FacilityAssetOperationGuard operations) {
		this.jdbc = jdbc;
		this.mapper = mapper;
		this.scope = scope;
		this.assets = assets;
		this.governance = governance;
		this.ownership = ownership;
		this.audit = audit;
		this.images = images;
		this.workflows = workflows;
		this.notifications = notifications;
		this.workflowAccess = workflowAccess;
		this.issues = issues;
		this.operations = operations;
	}

	public record Request(String operation, String organizationId, String destinationId, String assetId,
			String title, String reason, String destinationLocation, String destinationVenueId, String destinationLocationRemark,
			AssetCommand asset, List<AssetCommand> batch, FacilityAssetIssueService.Target issue,
			@com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
			Map<String, FacilityAssetImageService.EmbeddedImage> images) { }

	@Transactional(readOnly = true)
	public List<Map<String, Object>> list(String organizationId, int offset, int limit, Authentication actor) {
		String organization = scope.resolveOrganization(actor, organizationId);
		Set<String> visible = scope.visibleOrganizationIds(actor);
		String allowedDestination = visible == null ? "" : " AND (destination_id IS NULL OR destination_id IN (:visible))";
		return new NamedParameterJdbcTemplate(jdbc).queryForList("""
				SELECT id,operation,organization_id,destination_id,asset_id,title,reason,status,requested_by,requested_at,workflow_instance_id,
				    jsonb_array_length(COALESCE(NULLIF(details->'batch','null'::jsonb),'[]'::jsonb)) AS batch_count
				FROM fm_asset_lifecycle_request WHERE organization_id=:organization
				""" + allowedDestination + " ORDER BY requested_at DESC,id DESC OFFSET :offset LIMIT :limit",
				Map.of("organization", organization, "visible", visible == null ? Set.of() : visible,
						"offset", Math.max(0, offset), "limit", Math.clamp(limit, 1, 100)));
	}

	@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
	public PageView<Map<String, Object>> page(String organizationId, String keyword, String operation, String status,
			int page, int size, Authentication actor) {
		var args = new HashMap<String, Object>();
		args.put("organization", scope.resolveOrganization(actor, organizationId));
		var where = new StringBuilder(" FROM fm_asset_lifecycle_request WHERE organization_id=:organization");
		var visible = scope.visibleOrganizationIds(actor);
		if (visible != null) {
			where.append(" AND (destination_id IS NULL OR destination_id IN (:visible))");
			args.put("visible", visible);
		}
		if (keyword != null && !keyword.isBlank()) {
			where.append(" AND lower(concat_ws(' ', title, requested_by, reason)) LIKE :keyword ESCAPE '!'");
			args.put("keyword", FacilityAssetRegistryService.contains(keyword.strip().toLowerCase(Locale.ROOT)));
		}
		if (operation != null && !operation.isBlank()) {
			where.append(" AND operation=:operation");
			args.put("operation", operation);
		}
		if (PENDING_REVIEW.equals(status)) {
			where.append(" AND status IN ('PENDING_REVIEW','FIRST_REVIEW','SECOND_REVIEW')");
		} else if (status != null && !status.isBlank()) {
			where.append(" AND status=:status");
			args.put("status", status);
		}
		int number = Math.max(page, 0);
		int limit = Math.clamp(size, 1, 100);
		var named = new NamedParameterJdbcTemplate(jdbc);
		long total = named.queryForObject("SELECT count(*)" + where, args, Long.class);
		args.put("offset", (long) number * limit);
		args.put("limit", limit);
		var content = named.queryForList("""
				SELECT id,operation,organization_id,destination_id,asset_id,title,reason,status,requested_by,requested_at,workflow_instance_id,
				    jsonb_array_length(COALESCE(NULLIF(details->'batch','null'::jsonb),'[]'::jsonb)) AS batch_count
				""" + where + " ORDER BY requested_at DESC,id DESC OFFSET :offset LIMIT :limit", args);
		int pages = (int) Math.min(Integer.MAX_VALUE, (total + limit - 1) / limit);
		return new PageView<>(content, total, pages, number, limit, number == 0, number >= pages - 1);
	}

	@Transactional(readOnly = true)
	public Map<String, Object> detail(String requestId, Authentication actor) {
		Map<String, Object> request = find(requestId, false);
		requireScope(request, actor);
		request.put("details", decode(request));
		if (request.get("asset_id") instanceof String assetId && !ACQUIRE.equals(request.get("operation"))) {
			assets.findById(assetId).ifPresent(asset -> request.put("assetSummary",
					Map.of("assetCode", asset.getAssetCode(), "assetName", asset.getAssetName(), "location", asset.getLocation())));
		}
		request.put("batchAssetIds", jdbc.queryForList("""
				SELECT asset_id FROM fm_asset_acquisition_batch_item WHERE request_id=? ORDER BY row_number
				""", String.class, requestId));
		request.put("decisions", jdbc.queryForList("""
				SELECT review_level, reviewer, approved, comment_text, decided_at
				FROM fm_asset_lifecycle_decision WHERE request_id=? ORDER BY review_level
				""", requestId));
		return request;
	}

	/**
	 * Mobile photographed intake. OCR values remain editable client-side and only become
	 * asset-card data after the normal acquisition approval completes.
	 */
	public record MobileIntake(String organizationId, UUID clientKey, String assetName, String category, String source,
			String venueId, String locationRemark, Integer quantity, String reason, String serialNumber,
			String brand, String modelName, String specification) { }

	@Transactional
	public String submitMobile(MobileIntake form, MultipartFile photo, Authentication actor) {
		String organization = scope.resolveOrganization(actor, form.organizationId());
		UUID clientKey = form.clientKey();
		if (clientKey == null) throw new IllegalArgumentException("缺少批次提交标识");
		if (form.quantity() == null || form.quantity() < 1 || form.quantity() > 50) {
			throw new IllegalArgumentException("每批请填写 1 至 50 件");
		}
		String name = required(form.assetName(), 180, "资产名称");
		String category = required(form.category(), 64, "资产类型");
		String source = required(form.source(), 64, "资产来源");
		String venue = required(form.venueId(), 64, "存放场地");
		String reason = required(form.reason(), 2000, "入库说明");
		String serialNumber = optional(form.serialNumber(), 128);
		if (serialNumber != null && form.quantity() > 1) {
			throw new IllegalArgumentException("设备序列号对应单台资产，请将数量设为 1 后提交");
		}
		// Reserve the client key in the same transaction as starting the review.
		jdbc.update("""
				INSERT INTO fm_asset_mobile_intake(requested_by,client_key,organization_id)
				VALUES (?,?,?) ON CONFLICT DO NOTHING
				""", actor.getName(), clientKey, organization);
		var reservation = jdbc.queryForMap("""
				SELECT organization_id,request_id FROM fm_asset_mobile_intake
				WHERE requested_by=? AND client_key=? FOR UPDATE
				""", actor.getName(), clientKey);
		if (!organization.equals(reservation.get("organization_id"))) {
			throw new IllegalStateException("该批次已绑定其他机构，请重新发起");
		}
		if (reservation.get("request_id") instanceof String previous) return previous;
		if (photo == null || photo.isEmpty()) throw new IllegalArgumentException("请拍摄本批次资产照片");
		String prefix = "MB-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
		var batch = new ArrayList<AssetCommand>(form.quantity());
		for (int index = 1; index <= form.quantity(); index++) {
			var details = new com.chronos.facility.model.FacilityAssetDetails();
			details.setVenueId(venue);
			details.setLocationRemark(optional(form.locationRemark(), 300));
			details.setBrand(optional(form.brand(), 128));
			details.setModelName(optional(form.modelName(), 128));
			details.setSpecification(optional(form.specification(), 300));
			batch.add(new AssetCommand(prefix + "-" + index, name, category, serialNumber, organization, null,
					null, null, "IN_SERVICE", source, details));
		}
		var request = new Request(ACQUIRE, organization, null, null, "拍照批量入库 · " + name, reason,
				null, null, null, null, batch, null, null);
		String id = submit(request, photo, actor);
		jdbc.update("UPDATE fm_asset_mobile_intake SET request_id=? WHERE requested_by=? AND client_key=?",
				id, actor.getName(), clientKey);
		return id;
	}

	@Transactional
	public String submit(Request command, Authentication actor) {
		return submit(command, null, actor);
	}

	private String submit(Request command, MultipartFile batchPhoto, Authentication actor) {
		String operation = required(command.operation(), 16, "申请类型");
		if (!OPERATIONS.contains(operation)) throw new IllegalArgumentException("申请类型无效");
		String organization = scope.resolveOrganization(actor, command.organizationId());
		String destination = null;
		String assetId = null;
		Long assetVersion = null;
		String destinationLocation = null;
		var destinationDetails = new com.chronos.facility.model.FacilityAssetDetails();
		AssetCommand acquisition = null;
		List<AssetCommand> batch = null;
		FacilityAssetIssueService.Target issue = null;
		if (ACQUIRE.equals(operation)) {
			if (command.batch() != null) {
				if (command.asset() != null || command.batch().isEmpty() || command.batch().size() > MAX_ACQUISITION_ROWS) {
					throw new IllegalArgumentException("每批请提交 1 至 " + MAX_ACQUISITION_ROWS + " 条资产");
				}
				var assetCodes = new HashSet<String>();
				var sourceIds = new HashSet<String>();
				batch = new ArrayList<>(command.batch().size());
				for (int index = 0; index < command.batch().size(); index++) {
					try {
						batch.add(validateAcquisition(command.batch().get(index), organization, assetCodes, sourceIds));
					} catch (IllegalArgumentException error) {
						throw new IllegalArgumentException("第 " + (index + 1) + " 条资产：" + error.getMessage(), error);
					}
				}
			} else {
				acquisition = validateAcquisition(command.asset(), organization, new HashSet<>(), new HashSet<>());
			}
		} else {
			assetId = required(command.assetId(), 64, "资产");
			var asset = assets.findActiveForUpdate(assetId).orElseThrow(() -> new IllegalArgumentException("资产不存在或已删除"));
			if (!organization.equals(asset.getOrganizationId())) throw new AccessDeniedException("资产不属于当前机构");
			if (Set.of("RETIRED", "UNDER_REPAIR").contains(asset.getStatus())) {
				throw new IllegalStateException("当前资产状态不允许调拨或报废");
			}
			operations.requireAvailable(assetId, FacilityAssetIssueService.ISSUE.equals(operation));
			assetVersion = asset.getRowVersion();
			if (FacilityAssetIssueService.ISSUE.equals(operation)) issue = issues.validate(organization, command.issue());
			if ("TRANSFER".equals(operation)) {
				destination = required(command.destinationId(), 64, "调入机构");
				scope.requireOrganization(actor, destination);
				destinationDetails.setVenueId(required(command.destinationVenueId(), 64, "调入场地"));
				destinationDetails.setLocationRemark(optional(command.destinationLocationRemark(), 300));
				destinationLocation = governance.resolveLocation(destination, null, destinationDetails, null);
			}
		}
		String id = UUID.randomUUID().toString();
		String title = required(command.title(), 200, "申请标题");
		String reason = required(command.reason(), 2000, "申请说明");
		attachImportImages(command.images(), batch, id, actor);
		if (batchPhoto != null) {
			var attribution = ownership.requireIntakeOwnership(organization, actor.getName());
			String photoId = images.store(batchPhoto, FacilityAssetImageService.REQUEST_IMAGE, id, actor);
			// Add server-derived ownership after validating the user input and freeze it for review.
			for (var row : batch) {
				attribution.applyTo(row.details());
				row.details().setImageFileId(photoId);
			}
		}
		var normalized = new Request(operation, organization, destination, assetId, title, reason,
				destinationLocation, destinationDetails.getVenueId(), destinationDetails.getLocationRemark(),
				acquisition, batch, issue, null);
		jdbc.update("""
				INSERT INTO fm_asset_lifecycle_request(id,operation,organization_id,destination_id,asset_id,asset_version,
				    title,reason,details,status,requested_by,issue_recipient_employee_id)
				VALUES (?,?,?,?,?,?,?,?,CAST(? AS jsonb),?,?,?)
				""", id, operation, organization, destination, assetId, assetVersion, title, reason,
				encode(normalized), twoReviews(operation) ? "FIRST_REVIEW" : PENDING_REVIEW, actor.getName(),
				issue == null ? null : issue.employeeId());
		startWorkflow(find(id, true));
		audit.log(actor.getName(), "FACILITY_ASSET_REQUEST", "requestId=" + id + ",operation=" + operation);
		return id;
	}

	AssetCommand validateAcquisition(AssetCommand asset, String organization, Set<String> codes, Set<String> sourceIds) {
		if (asset == null) throw new IllegalArgumentException("请填写入库资产信息");
		if (asset.organizationId() != null && !organization.equals(asset.organizationId())) {
			throw new IllegalArgumentException("资产所属机构与当前机构不一致");
		}
		String location = governance.resolveLocation(organization, asset.location(), asset.details(), null);
		var normalized = governance.normalizeAsset(new AssetCommand(required(asset.assetCode(), 64, "资产编号"),
				required(asset.assetName(), 200, "资产名称"), required(asset.category(), 64, "资产类型"),
				optional(asset.serialNumber(), 128), organization, location,
				asset.purchaseDate(), asset.warrantyExpiry(), asset.status(), asset.source(), asset.details()), null);
		if (!codes.add(normalized.assetCode()) || assets.assetCodeReserved(normalized.assetCode(), null)) {
			throw new IllegalArgumentException("资产编号重复或已入库：" + normalized.assetCode());
		}
		String legacyId = normalized.details() == null ? null : optional(normalized.details().getLegacySourceId(), 64);
		if (legacyId != null && (!sourceIds.add(legacyId)
				|| assets.legacyIdReserved(organization, legacyId))) {
			throw new IllegalArgumentException("原系统 ID 重复或已入库：" + legacyId);
		}
		if (normalized.details() != null) {
			normalized.details().setLegacySourceId(legacyId);
			normalized.details().setDepartmentId(null);
			normalized.details().setCustodianPositionId(null);
			normalized.details().setCustodianEmployeeId(null);
			normalized.details().setImageFileId(null);
		}
		return normalized;
	}

	private void attachImportImages(Map<String, FacilityAssetImageService.EmbeddedImage> embedded, List<AssetCommand> batch,
			String requestId, Authentication actor) {
		if (embedded == null || embedded.isEmpty()) return;
		if (batch == null) throw new IllegalArgumentException("图片必须属于当前入库批次");
		var rows = new HashMap<String, AssetCommand>();
		batch.forEach(row -> rows.put(row.assetCode(), row));
		if (!rows.keySet().containsAll(embedded.keySet())) throw new IllegalArgumentException("图片必须属于当前入库批次");
		long bytes = 0;
		for (var image : embedded.values()) {
			bytes += FacilityAssetImageService.decode(image).length;
			if (bytes > FacilityAssetImageService.MAX_SIZE) throw new IllegalArgumentException("导入图片合计不能超过 5 MB");
		}
		for (var entry : embedded.entrySet()) {
			var details = rows.get(entry.getKey()).details();
			if (details == null) throw new IllegalArgumentException("图片缺少对应的资产档案");
			details.setImageFileId(images.importImage(entry.getValue(), requestId, actor));
		}
	}

	@Transactional(readOnly = true)
	public com.chronos.file.service.ManagedFileService.FileContent image(String requestId, String fileId, Authentication actor) {
		requireScope(find(requestId, false), actor);
		return images.readRequest(requestId, fileId);
	}

	@Transactional
	public void migratePending(String id) {
		var row = find(id, true);
		if (row.get("workflow_instance_id") == null && awaitingReview(row) && OPERATIONS.contains(row.get("operation"))) startWorkflow(row);
	}

	private void startWorkflow(Map<String, Object> row) {
		String id = row.get("id").toString();
		workflows.startByCode(flowCode(row), id, workflowForm(row), row.get("requested_by").toString());
	}

	@EventListener
	public void workflowStarted(WorkflowStartedEvent event) {
		if (!workflowAccess.supports(event.flowCode())) return;
		String id = java.util.Objects.toString(event.mainFormData().get("requestId"), "");
		var row = find(id, true);
		String businessKey = jdbc.queryForObject("SELECT business_key FROM wf_instance WHERE id=?", String.class, event.instanceId());
		if (!id.equals(businessKey) || !awaitingReview(row) || !OPERATIONS.contains(row.get("operation"))
				|| row.get("workflow_instance_id") != null
				|| !flowCode(row).equals(event.flowCode()) || !event.actor().equals(row.get("requested_by"))
				|| !workflowAccess.canStart(row, event.actor()) || !workflowForm(row).equals(event.mainFormData())) {
			throw new AccessDeniedException("请从资产申请发起对应流程");
		}
		boolean finalOnly = "SECOND_REVIEW".equals(row.get("status"));
		var candidates = reviewers(row, !finalOnly && twoReviews(row.get("operation")) ? 2 : 1);
		event.runtimeVariables().put("assetReviewers", candidates);
		jdbc.update("UPDATE fm_asset_lifecycle_request SET workflow_instance_id=? WHERE id=?", event.instanceId(), id);
		notifyReviewers(row, candidates, finalOnly ? 2 : 1);
	}

	@EventListener
	public void workflowApproval(WorkflowTaskApprovalEvent event) {
		if (!workflowAccess.supports(event.flowCode())) return;
		var row = byWorkflow(event.instanceId());
		int stage = stage(row);
		boolean firstOfTwo = stage == 1 && twoReviews(row.get("operation"));
		boolean secondNode = stage == 2 && !event.flowCode().endsWith("_FINAL");
		if (!(secondNode ? "final_review" : "review").equals(event.nodeKey())) {
			throw new IllegalStateException("资产流程审核节点和业务阶段不一致");
		}
		recordDecision(row, stage, event.actor(), true, event.comment());
		if (firstOfTwo) {
			var candidates = reviewers(row, 1);
			// Flowable creates the next task inside the current approval transaction.
			event.runtimeVariables().put("chronosAssignees_final_review", candidates);
			event.runtimeVariables().put("chronosAssignee_final_review", candidates.getFirst());
			setStatus(row, "SECOND_REVIEW");
			notifyReviewers(row, candidates, 2);
		}
	}

	@EventListener
	public void workflowCompleted(WorkflowCompletedEvent event) {
		if (!workflowAccess.supports(event.flowCode())) return;
		var row = byWorkflow(event.instanceId());
		int requiredLevel = twoReviews(row.get("operation")) ? 2 : stage(row);
		if (!Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM fm_asset_lifecycle_decision
				    WHERE request_id=? AND review_level=? AND reviewer=? AND approved)
				""", Boolean.class, row.get("id"), requiredLevel, event.completedBy()))) {
			throw new IllegalStateException("资产审核尚未完成，不能正式生效");
		}
		if (FacilityAssetIssueService.ISSUE.equals(row.get("operation"))) {
			issues.approved(row, decode(row).issue());
			setStatus(row, "AWAITING_HANDOVER");
			return;
		}
		apply(row.get("id").toString(), row, event.completedBy());
		setStatus(row, "COMPLETED");
	}

	@EventListener
	public void workflowRejected(WorkflowRejectedEvent event) {
		if (!workflowAccess.supports(event.flowCode())) return;
		var row = byWorkflow(event.instanceId());
		recordDecision(row, stage(row), event.rejectedBy(), false, event.comment());
		setStatus(row, "REJECTED");
	}

	@EventListener
	public void workflowClosed(WorkflowClosedEvent event) {
		if (workflowAccess.supports(event.flowCode())) setStatus(byWorkflow(event.instanceId()), event.status());
	}

	private void recordDecision(Map<String, Object> row, int stage, String actor, boolean approved, String comment) {
		if (!workflowAccess.canReview(row, actor) || pastReviewers(row).contains(actor)) {
			throw new AccessDeniedException("审批人须有当前机构资产审核权限，发起人和已审核人员不可继续审核");
		}
		jdbc.update("""
				INSERT INTO fm_asset_lifecycle_decision(request_id,review_level,reviewer,approved,comment_text)
				VALUES (?,?,?,?,?)
				""", row.get("id"), stage, actor, approved, required(comment, 2000, "审批意见"));
		audit.log(actor, "FACILITY_ASSET_DECISION", "requestId=" + row.get("id") + ",level=" + stage + ",approved=" + approved);
	}

	private List<String> pastReviewers(Map<String, Object> row) {
		return jdbc.queryForList("SELECT reviewer FROM fm_asset_lifecycle_decision WHERE request_id=?", String.class, row.get("id"));
	}

	private List<String> reviewers(Map<String, Object> row, int required) {
		var candidates = workflowAccess.candidates(row, pastReviewers(row));
		if (candidates.size() < required) {
			throw new IllegalStateException("当前机构需要至少 " + required + " 名可办理本阶段的独立资产审核员，请检查审核权限及机构范围");
		}
		return candidates;
	}

	private void notifyReviewers(Map<String, Object> row, List<String> candidates, int stage) {
		notifications.enqueueUserEvents("FACILITY_ASSET_APPROVAL_PENDING", row.get("id").toString(), candidates,
				stage == 1 ? "待审核资产申请" : "待终审资产申请", row.get("title").toString(), "review-" + stage);
	}

	private Map<String, Object> workflowForm(Map<String, Object> row) {
		String organization = jdbc.queryForObject("SELECT organization_name FROM t_organization WHERE id=?", String.class,
				row.get("organization_id"));
		return Map.of("requestId", row.get("id"), "title", row.get("title"),
				"reason", row.get("reason"), "organization", organization);
	}

	private String flowCode(Map<String, Object> row) {
		return FacilityAssetWorkflowAccess.PREFIX + ("SECOND_REVIEW".equals(row.get("status")) ? "FINAL" : row.get("operation"));
	}

	private boolean twoReviews(Object operation) {
		return "TRANSFER".equals(operation) || "RETIRE".equals(operation);
	}

	private boolean awaitingReview(Map<String, Object> row) {
		return Set.of(PENDING_REVIEW, "FIRST_REVIEW", "SECOND_REVIEW").contains(row.get("status"));
	}

	private int stage(Map<String, Object> row) {
		if (!awaitingReview(row) || !OPERATIONS.contains(row.get("operation"))) {
			throw new IllegalStateException("该资产申请已结束或其流程已停用");
		}
		return "SECOND_REVIEW".equals(row.get("status")) ? 2 : 1;
	}

	private Map<String, Object> byWorkflow(String instanceId) {
		return jdbc.queryForList("SELECT * FROM fm_asset_lifecycle_request WHERE workflow_instance_id=? FOR UPDATE", instanceId)
				.stream().findFirst().orElseThrow(() -> new IllegalStateException("流程没有关联资产申请"));
	}

	private void setStatus(Map<String, Object> row, String status) {
		jdbc.update("UPDATE fm_asset_lifecycle_request SET status=? WHERE id=?", status, row.get("id"));
	}

	private void apply(String requestId, Map<String, Object> row, String actor) {
		Request request = decode(row);
		switch (request.operation()) {
			case ACQUIRE -> {
				if (request.batch() == null) {
					String id = governance.saveAsset(null, request.asset()).getId();
					assets.flush();
					jdbc.update("UPDATE fm_asset_lifecycle_request SET asset_id=? WHERE id=?", id, requestId);
				} else {
					applyBatch(requestId, request.batch());
				}
			}
			case "TRANSFER", "RETIRE" -> {
				// The reviewed snapshot must still match the live asset at final approval.
				String changes = "TRANSFER".equals(request.operation())
						? "organization_id=?, location=?, venue_id=?, location_remark=?" + (request.organizationId().equals(request.destinationId()) ? "" :
								", department_id=NULL, custodian_position_id=NULL, custodian_employee_id=NULL"
								+ ", department_name=NULL, custodian_position=NULL, custodian_name=NULL")
						: "status='RETIRED'";
				var values = new java.util.ArrayList<Object>();
				if ("TRANSFER".equals(request.operation())) {
					values.add(request.destinationId());
					var destinationDetails = new com.chronos.facility.model.FacilityAssetDetails();
					destinationDetails.setVenueId(request.destinationVenueId());
					values.add(governance.resolveLocation(request.destinationId(), request.destinationLocation(), destinationDetails, null));
					values.add(destinationDetails.getVenueId());
					values.add(request.destinationLocationRemark());
				}
				values.add(actor);
				values.add(request.assetId());
				values.add(request.organizationId());
				values.add(row.get("asset_version"));
				int changed = jdbc.update("UPDATE fm_asset SET " + changes
						+ ", row_version=row_version+1, last_update_by=?, last_update_time=CURRENT_TIMESTAMP"
						+ " WHERE id=? AND organization_id=? AND row_version=? AND deleted_at IS NULL AND status IN ('IN_SERVICE','OUT_OF_SERVICE')",
						values.toArray());
				if (changed != 1) throw new IllegalStateException("资产资料或状态已变更，请重新提交申请");
			}
			default -> throw new IllegalStateException("资产申请类型无效");
		}
	}

	private void applyBatch(String requestId, List<AssetCommand> batch) {
		List<Object[]> items = new ArrayList<>(batch.size());
		for (int index = 0; index < batch.size(); index++) {
			AssetCommand item = batch.get(index);
			try {
				items.add(new Object[] { requestId, index + 1, governance.saveAsset(null, item).getId() });
			} catch (IllegalArgumentException | IllegalStateException error) {
				throw new IllegalStateException("资产 " + item.assetCode() + " 入库失败：" + error.getMessage(), error);
			}
		}
		assets.flush();
		jdbc.batchUpdate("""
				INSERT INTO fm_asset_acquisition_batch_item(request_id,row_number,asset_id) VALUES (?,?,?)
				""", items);
	}

	private Map<String, Object> find(String id, boolean lock) {
		var rows = jdbc.queryForList("SELECT * FROM fm_asset_lifecycle_request WHERE id=?" + (lock ? " FOR UPDATE" : ""), id);
		if (rows.isEmpty()) throw new IllegalArgumentException("资产申请不存在");
		return rows.getFirst();
	}

	private void requireScope(Map<String, Object> request, Authentication actor) {
		scope.requireOrganization(actor, request.get("organization_id").toString());
		if (request.get("destination_id") != null) {
			scope.requireOrganization(actor, request.get("destination_id").toString());
		}
	}

	private String encode(Request request) {
		try {
			return mapper.writeValueAsString(request);
		} catch (JsonProcessingException error) {
			throw new IllegalStateException("资产申请记录无法保存", error);
		}
	}

	private Request decode(Map<String, Object> row) {
		try {
			return mapper.readValue(row.get("details").toString(), Request.class);
		} catch (JsonProcessingException error) {
			throw new IllegalStateException("资产申请记录无法读取", error);
		}
	}

	private String required(String value, int maximum, String label) {
		if (value == null || value.isBlank() || value.strip().length() > maximum) {
			throw new IllegalArgumentException(label + "不能为空或超过" + maximum + "个字符");
		}
		return value.strip();
	}

	private String optional(String value, int maximum) {
		return value == null || value.isBlank() ? null : required(value, maximum, "序列号");
	}
}
