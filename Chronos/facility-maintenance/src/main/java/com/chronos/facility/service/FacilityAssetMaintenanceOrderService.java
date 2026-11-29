package com.chronos.facility.service;

import static com.chronos.facility.service.FacilityAssetIssueService.required;
import static com.chronos.facility.service.FacilityAssetIssueService.str;

import com.chronos.commons.model.PageView;
import com.chronos.facility.dao.FacilityAssetRepository;
import com.chronos.file.service.ManagedFileService.FileContent;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.workflow.WorkflowNotificationService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FacilityAssetMaintenanceOrderService {
	private final JdbcTemplate jdbc;
	private final NamedParameterJdbcTemplate named;
	private final FacilityAssetRepository assets;
	private final DirectoryDataScopeGuard scopes;
	private final FacilityAssetOwnershipService ownership;
	private final FacilityAssetOperationGuard operations;
	private final FacilityAssetImageService images;
	private final WorkflowNotificationService notices;

	public FacilityAssetMaintenanceOrderService(JdbcTemplate jdbc, FacilityAssetRepository assets,
			DirectoryDataScopeGuard scopes, FacilityAssetOwnershipService ownership, FacilityAssetOperationGuard operations,
			FacilityAssetImageService images, WorkflowNotificationService notices) {
		this.jdbc = jdbc;
		this.named = new NamedParameterJdbcTemplate(jdbc);
		this.assets = assets;
		this.scopes = scopes;
		this.ownership = ownership;
		this.operations = operations;
		this.images = images;
		this.notices = notices;
	}

	public record Create(String organizationId, String assetId, String title, String description) {}
	public record Decision(String note, String assetStatus) {}

	@Transactional
	public String create(Create command, Authentication actor) {
		String org = scopes.resolveOrganization(actor, command.organizationId());
		String assetId = required(command.assetId(), 64, "资产");
		var asset = assets.findActiveForUpdate(assetId).orElseThrow(() -> new IllegalArgumentException("资产不存在"));
		if (!org.equals(asset.getOrganizationId())) throw new AccessDeniedException("资产不属于当前机构");
		if (!List.of("IN_SERVICE","OUT_OF_SERVICE").contains(asset.getStatus())) {
			throw new IllegalStateException("当前资产状态不能新建维保工单");
		}
		operations.requireAvailable(assetId, true);
		String id = UUID.randomUUID().toString();
		String title = required(command.title(), 200, "工单标题");
		String description = required(command.description(), 2000, "问题或保养说明");
		jdbc.update("""
				INSERT INTO fm_asset_maintenance_order(id,organization_id,asset_id,asset_code,asset_name,title,description,status,created_by)
				VALUES (?,?,?,?,?,?,?,'OPEN',?)
				""", id, org, assetId, asset.getAssetCode(), asset.getAssetName(), title, description, actor.getName());
		event(id, "CREATE", "OPEN", actor, description, null);
		return id;
	}

	@Transactional
	public void assign(String id, String employee, Authentication actor) {
		var row = accessible(id, actor, true, true);
		expect(row, "OPEN", "ASSIGNED");
		var worker = ownership.activeAccount(str(row, "organization_id"), null, required(employee, 64, "维保人员"));
		if (worker.id().equals(row.get("technician_employee_id"))) return;
		jdbc.update("""
				UPDATE fm_asset_maintenance_order SET technician_employee_id=?,technician_name=?,status='ASSIGNED' WHERE id=?
				""", worker.id(), worker.name(), id);
		event(id, "DISPATCH", "ASSIGNED", actor, worker.name(), null);
		notices.enqueueUserEvents("FACILITY_ASSET_MAINTENANCE_ASSIGNED", id, List.of(worker.code()), "资产维保待办理",
				"请到门户「资产办理」查看：" + row.get("title"), "dispatch-" + jdbc.queryForObject(
						"SELECT max(id) FROM fm_asset_maintenance_event WHERE order_id=?", Long.class, id));
	}

	@Transactional
	public void start(String id, Authentication actor) {
		var row = accessible(id, actor, false, true);
		if ("IN_PROGRESS".equals(row.get("status"))) return;
		expect(row, "ASSIGNED");
		var asset = assets.findActiveForUpdate(str(row, "asset_id")).orElseThrow(() -> new IllegalStateException("资产不存在"));
		if (!asset.getOrganizationId().equals(row.get("organization_id")) ||
				!List.of("IN_SERVICE","OUT_OF_SERVICE").contains(asset.getStatus())) {
			throw new IllegalStateException("资产归属或状态已变更，无法开工");
		}
		changeAssetStatus(asset.getId(), "UNDER_REPAIR", actor);
		jdbc.update("UPDATE fm_asset_maintenance_order SET status='IN_PROGRESS',original_asset_status=? WHERE id=?", asset.getStatus(), id);
		event(id, "START", "IN_PROGRESS", actor, null, null);
	}

	@Transactional
	public void finish(String id, String note, MultipartFile photo, Authentication actor) {
		var row = accessible(id, actor, false, true);
		if ("AWAITING_ACCEPTANCE".equals(row.get("status"))) return;
		expect(row, "IN_PROGRESS");
		String report = required(note, 2000, "维修结果");
		String image = images.store(photo, FacilityAssetImageService.MAINTENANCE_IMAGE, id, actor);
		setStatus(id, "AWAITING_ACCEPTANCE");
		event(id, "FINISH", "AWAITING_ACCEPTANCE", actor, report, image);
		notices.enqueueUserEvents("FACILITY_ASSET_MAINTENANCE_FINISHED", id, List.of(str(row, "created_by")),
				"资产维保待验收", str(row,"title"), "finished-" + image);
	}

	@Transactional
	public void decide(String id, boolean accepted, Decision decision, Authentication actor) {
		var row = accessible(id, actor, true, true);
		boolean ownWork = Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS(SELECT 1 FROM t_admin_user WHERE username=? AND employee_id=?)
				""", Boolean.class, actor.getName(), row.get("technician_employee_id")));
		if (ownWork) throw new AccessDeniedException("维保人员不能验收自己办理的工单");
		if (accepted && "COMPLETED".equals(row.get("status"))) return;
		expect(row, "AWAITING_ACCEPTANCE");
		String note = required(decision.note(), 2000, accepted ? "验收意见" : "返工原因");
		if (accepted) {
			String status = decision.assetStatus();
			if (!List.of("IN_SERVICE", "OUT_OF_SERVICE").contains(status == null ? "" : status)) {
				throw new IllegalArgumentException("请选择验收后的资产状态");
			}
			updateAssetFromWork(row, status, actor);
			setStatus(id, "COMPLETED");
			event(id, "ACCEPT", "COMPLETED", actor, note, null);
		} else {
			var worker = ownership.activeAccount(str(row,"organization_id"), null, str(row,"technician_employee_id"));
			setStatus(id, "IN_PROGRESS");
			event(id, "REWORK", "IN_PROGRESS", actor, note, null);
			notices.enqueueUserEvents("FACILITY_ASSET_MAINTENANCE_REWORK", id, List.of(worker.code()),
					"资产维保待返工", note, "rework-" + jdbc.queryForObject(
							"SELECT max(id) FROM fm_asset_maintenance_event WHERE order_id=?", Long.class, id));
		}
	}

	@Transactional
	public void cancel(String id, String reason, Authentication actor) {
		var row = accessible(id, actor, true, true);
		expect(row, "OPEN","ASSIGNED","IN_PROGRESS");
		String note = required(reason, 2000, "取消原因");
		if ("IN_PROGRESS".equals(row.get("status"))) updateAssetFromWork(row, str(row, "original_asset_status"), actor);
		setStatus(id, "CANCELLED");
		event(id, "CANCEL", "CANCELLED", actor, note, null);
	}

	@Transactional(readOnly = true)
	public PageView<Map<String, Object>> page(String org, String assetId, String keyword, String status,
			int page, int size, Authentication actor, boolean management) {
		var args = new MapSqlParameterSource();
		String from = """
				FROM fm_asset_maintenance_order o WHERE (:status='' OR o.status=:status)
				  AND strpos(lower(concat_ws(' ',o.asset_code,o.asset_name,o.title,o.technician_name)),lower(:keyword))>0
				""";
		if (management) {
			from += " AND o.organization_id=:organization";
			args.addValue("organization", scopes.resolveOrganization(actor, org));
		} else {
			from += " AND o.technician_employee_id=(SELECT employee_id FROM t_admin_user WHERE username=:actor)";
			args.addValue("actor", actor.getName());
			var visible = scopes.visibleOrganizationIds(actor);
			if (visible != null) {
				if (visible.isEmpty()) return FacilityAssetPage.empty(page,size);
				from += " AND o.organization_id IN (:allowed)";
				args.addValue("allowed", visible);
			}
		}
		if (assetId != null && !assetId.isBlank()) {
			from += " AND o.asset_id=:asset";
			args.addValue("asset", assetId);
		}
		return FacilityAssetPage.query(named,"SELECT o.*",from,"o.created_at DESC,o.id",args,keyword,status,page,size);
	}

	@Transactional(readOnly = true)
	public Map<String, Object> detail(String id, Authentication actor, boolean management) {
		return accessible(id, actor, management, false);
	}

	@Transactional(readOnly = true)
	public PageView<Map<String, Object>> history(String id, String keyword, String status, int page, int size,
			Authentication actor, boolean management) {
		accessible(id, actor, management, false);
		return FacilityAssetPage.query(named,"SELECT e.*", """
				FROM fm_asset_maintenance_event e WHERE e.order_id=:id
				  AND (:status='' OR e.status=:status)
				  AND strpos(lower(concat_ws(' ',e.actor,e.note)),lower(:keyword))>0
				""","e.id DESC",new MapSqlParameterSource("id",id),keyword,status,page,size);
	}

	@Transactional(readOnly = true)
	public FileContent photo(String id, String fileId, Authentication actor, boolean management) {
		accessible(id,actor,management,false);
		return images.readMaintenance(id,fileId);
	}

	private Map<String,Object> accessible(String id, Authentication actor, boolean management, boolean lock) {
		var row = jdbc.queryForList("SELECT * FROM fm_asset_maintenance_order WHERE id=?" + (lock ? " FOR UPDATE" : ""),id)
				.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("资产维保工单不存在"));
		String org = str(row,"organization_id");
		scopes.requireOrganization(actor,org);
		if (!management && (row.get("technician_employee_id")==null
				|| !actor.getName().equals(ownership.activeAccount(org,null,str(row,"technician_employee_id")).code()))) {
			throw new AccessDeniedException("无权办理该资产维保工单");
		}
		return row;
	}

	private void updateAssetFromWork(Map<String,Object> order, String status, Authentication actor) {
		var asset = assets.findActiveForUpdate(str(order,"asset_id")).orElseThrow(() -> new IllegalStateException("资产不存在"));
		if (!asset.getOrganizationId().equals(order.get("organization_id")) || !"UNDER_REPAIR".equals(asset.getStatus())) {
			throw new IllegalStateException("资产档案或状态已变更，请核对维保工单");
		}
		changeAssetStatus(asset.getId(), status, actor);
	}

	private void changeAssetStatus(String id, String state, Authentication actor) {
		jdbc.update("""
				UPDATE fm_asset SET status=?,row_version=row_version+1,last_update_by=?,last_update_time=now() WHERE id=?
				""", state, actor.getName(), id);
	}

	private void setStatus(String id, String status) {
		jdbc.update("UPDATE fm_asset_maintenance_order SET status=? WHERE id=?", status, id);
	}

	private void event(String id, String action, String status, Authentication actor, String note, String file) {
		jdbc.update("INSERT INTO fm_asset_maintenance_event(order_id,action,status,actor,note,photo_id) VALUES (?,?,?,?,?,?)",
				id,action,status,actor.getName(),note,file);
	}

	private static void expect(Map<String,Object> row, String... allowed) {
		if (!List.of(allowed).contains(row.get("status"))) throw new IllegalStateException("当前工单状态不允许此操作");
	}
}
