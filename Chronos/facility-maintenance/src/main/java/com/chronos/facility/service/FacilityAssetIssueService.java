package com.chronos.facility.service;

import com.chronos.commons.model.PageView;
import com.chronos.facility.dao.FacilityAssetRepository;
import com.chronos.facility.model.FacilityAssetDetails;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.service.iService.IAuditLogService;
import com.chronos.workflow.WorkflowNotificationService;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityAssetIssueService {
	public static final String ISSUE = "ISSUE";
	private final JdbcTemplate jdbc;
	private final DirectoryDataScopeGuard scopes;
	private final FacilityAssetRepository assets;
	private final FacilityAssetOwnershipService ownership;
	private final FacilityAssetGovernanceService governance;
	private final WorkflowNotificationService notices;
	private final IAuditLogService audit;

	public FacilityAssetIssueService(JdbcTemplate jdbc, DirectoryDataScopeGuard scopes, FacilityAssetRepository assets,
			FacilityAssetOwnershipService ownership, FacilityAssetGovernanceService governance, WorkflowNotificationService notices,
			IAuditLogService audit) {
		this.jdbc = jdbc;
		this.scopes = scopes;
		this.assets = assets;
		this.ownership = ownership;
		this.governance = governance;
		this.notices = notices;
		this.audit = audit;
	}

	public record Target(String departmentId, String employeeId, String venueId, String locationRemark,
			String departmentName, String employeeName, String location) {}

	Target validate(String organization, Target input) {
		if (input == null) throw new IllegalArgumentException("请填写领用部门、领用人和后续存放场地");
		var details = new FacilityAssetDetails();
		details.setDepartmentId(required(input.departmentId(), 64, "领用部门"));
		details.setCustodianEmployeeId(required(input.employeeId(), 64, "领用人"));
		details.setVenueId(required(input.venueId(), 64, "存放场地"));
		String remark = input.locationRemark() == null || input.locationRemark().isBlank() ? null
				: required(input.locationRemark(), 300, "位置备注");
		ownership.apply(organization, null, details);
		ownership.activeAccount(organization, details.getDepartmentId(), details.getCustodianEmployeeId());
		String path = governance.resolveLocation(organization, null, details, null);
		return new Target(details.getDepartmentId(), details.getCustodianEmployeeId(), details.getVenueId(), remark,
				details.getDepartmentName(), details.getCustodianName(), path);
	}

	void approved(Map<String, Object> row, Target target) {
		requireAssetSnapshot(row);
		validate(str(row, "organization_id"), target);
	}

	@Transactional
	public void handover(String requestId, Authentication actor) {
		var row = issue(requestId);
		String org = str(row, "organization_id");
		scopes.requireOrganization(actor, org);
		String status = str(row, "status");
		if ("AWAITING_RECEIPT".equals(status) && actor.getName().equals(row.get("handed_over_by"))) return;
		if (!"AWAITING_HANDOVER".equals(status)) throw new IllegalStateException("申请未处于待出库交接状态");
		requireAssetSnapshot(row);
		Target target = target(row);
		var recipient = ownership.activeAccount(org, target.departmentId(), target.employeeId());
		if (actor.getName().equals(recipient.code())) throw new AccessDeniedException("请由另一位资产管理员办理实物交接");
		jdbc.update("""
				UPDATE fm_asset_lifecycle_request SET status='AWAITING_RECEIPT',handed_over_by=?,handed_over_at=now() WHERE id=?
				""", actor.getName(), requestId);
		notices.enqueueUserEvents("FACILITY_ASSET_ISSUE_RECEIPT", requestId, List.of(recipient.code()), "资产待签收",
				"请在门户「资产办理」中签收：" + row.get("title"), "handover");
		audit.log(actor.getName(), "FACILITY_ASSET_ISSUE_HANDOVER", "requestId=" + requestId);
	}

	@Transactional
	public void receive(String requestId, Authentication actor) {
		var row = issue(requestId);
		String org = str(row, "organization_id");
		scopes.requireOrganization(actor, org);
		Target target = target(row);
		if (!actor.getName().equals(ownership.activeAccount(org, target.departmentId(), target.employeeId()).code())) {
			throw new AccessDeniedException("只有指定领用人可以签收");
		}
		String status = str(row, "status");
		if ("COMPLETED".equals(status) && actor.getName().equals(row.get("received_by"))) return;
		if (!"AWAITING_RECEIPT".equals(status)) throw new IllegalStateException("资产管理员完成实物交接后才可签收");
		requireAssetSnapshot(row);
		Target current = validate(org, target);
		jdbc.update("""
				UPDATE fm_asset SET department_id=?,department_name=?,custodian_employee_id=?,custodian_name=?,
				    custodian_position_id=NULL,custodian_position=NULL,venue_id=?,location=?,location_remark=?,
				    row_version=row_version+1,last_update_by=?,last_update_time=now()
				WHERE id=?
				""", current.departmentId(), current.departmentName(), current.employeeId(), current.employeeName(),
				current.venueId(), current.location(), current.locationRemark(), actor.getName(), row.get("asset_id"));
		jdbc.update("""
				UPDATE fm_asset_lifecycle_request SET status='COMPLETED',received_by=?,received_at=now() WHERE id=?
				""", actor.getName(), requestId);
		audit.log(actor.getName(), "FACILITY_ASSET_ISSUE_RECEIPT", "requestId=" + requestId + ",assetId=" + row.get("asset_id"));
	}

	@Transactional
	public void cancel(String requestId, Authentication actor) {
		var row = issue(requestId);
		scopes.requireOrganization(actor, str(row, "organization_id"));
		if (!"AWAITING_HANDOVER".equals(row.get("status"))) throw new IllegalStateException("仅待交接申请可取消");
		jdbc.update("UPDATE fm_asset_lifecycle_request SET status='WITHDRAWN' WHERE id=?", requestId);
		audit.log(actor.getName(), "FACILITY_ASSET_ISSUE_CANCEL", "requestId=" + requestId);
	}

	@Transactional(readOnly = true)
	public PageView<Map<String, Object>> mine(String keyword, String status, int page, int size, Authentication actor) {
		var visible = scopes.visibleOrganizationIds(actor);
		var args = new MapSqlParameterSource().addValue("actor", actor.getName());
		String from = """
				FROM fm_asset_lifecycle_request r JOIN t_admin_user u ON u.employee_id=r.issue_recipient_employee_id
				LEFT JOIN fm_asset a ON a.id=r.asset_id
				WHERE u.username=:actor AND r.operation='ISSUE' AND r.status IN ('AWAITING_RECEIPT','COMPLETED')
				  AND (:status='' OR r.status=:status)
				  AND strpos(lower(concat_ws(' ',r.title,a.asset_code,a.asset_name)),lower(:keyword))>0
				""";
		if (visible != null) {
			if (visible.isEmpty()) return FacilityAssetPage.empty(page, size);
			from += " AND r.organization_id IN (:organizations)";
			args.addValue("organizations", visible);
		}
		return FacilityAssetPage.query(new NamedParameterJdbcTemplate(jdbc), """
				SELECT r.id,r.title,r.status,r.reason,r.handed_over_by,r.handed_over_at,r.received_at,
				       a.asset_code,a.asset_name,r.details->'issue'->>'location' AS location
				""", from, "r.requested_at DESC,r.id", args, keyword, status, page, size);
	}

	private Map<String, Object> issue(String id) {
		return jdbc.queryForList("""
				SELECT *,details->'issue'->>'departmentId' AS issue_department,
				       details->'issue'->>'venueId' AS issue_venue,
				       details->'issue'->>'locationRemark' AS issue_remark
				FROM fm_asset_lifecycle_request WHERE id=? AND operation='ISSUE' FOR UPDATE
				""", id).stream().findFirst().orElseThrow(() -> new IllegalArgumentException("资产出库申请不存在"));
	}

	private Target target(Map<String, Object> row) {
		return new Target(str(row,"issue_department"),str(row,"issue_recipient_employee_id"),str(row,"issue_venue"),
				(String) row.get("issue_remark"),null,null,null);
	}

	private void requireAssetSnapshot(Map<String, Object> row) {
		var asset = assets.findActiveForUpdate(str(row, "asset_id")).orElseThrow(() -> new IllegalStateException("资产已不存在"));
		if (!asset.getOrganizationId().equals(row.get("organization_id")) || !asset.getRowVersion().equals(row.get("asset_version"))
				|| !List.of("IN_SERVICE","OUT_OF_SERVICE").contains(asset.getStatus())) {
			throw new IllegalStateException("资产档案或状态已变化，请重新发起出库");
		}
	}

	static String str(Map<String, Object> row, String key) {
		return java.util.Objects.toString(row.get(key), "");
	}

	static String required(String value, int max, String label) {
		if (value == null || value.isBlank() || value.strip().length()>max) {
			throw new IllegalArgumentException(label + "不能为空或超过 " + max + " 个字符");
		}
		return value.strip();
	}
}
