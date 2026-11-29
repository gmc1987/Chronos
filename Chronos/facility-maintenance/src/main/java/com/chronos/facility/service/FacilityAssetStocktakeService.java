package com.chronos.facility.service;

import com.chronos.commons.model.PageView;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.workflow.WorkflowNotificationService;
import com.chronos.workflow.WorkflowService;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityAssetStocktakeService {
	public static final String FLOW = "FACILITY_STOCKTAKE";
	private static final String GROUP = """
			SELECT g.*,s.organization_id,s.title,s.status AS stocktake_status,
			    (SELECT count(*) FROM fm_asset_stocktake_item i WHERE i.group_id=g.id) AS item_count,
			    (SELECT count(*) FROM fm_asset_stocktake_observation o WHERE o.group_id=g.id AND o.attempt=g.attempt) AS counted,
			    (SELECT r.opinion FROM fm_asset_stocktake_review r WHERE r.group_id=g.id AND r.attempt=g.attempt-1) AS last_opinion
			  FROM fm_asset_stocktake_group g JOIN fm_asset_stocktake s ON s.id=g.stocktake_id
			""";
	private static final String ELIGIBLE = """
			(g.department_id IS NULL OR EXISTS (
			    SELECT 1 FROM t_employee_assignment a JOIN t_admin_user u ON u.employee_id=a.employee_id
			    WHERE u.username=:actor AND a.organization_id=s.organization_id
			      AND a.organization_unit_id=g.department_id AND a.status=1
			      AND (a.effective_from IS NULL OR a.effective_from<=CURRENT_DATE)
			      AND (a.effective_to IS NULL OR a.effective_to>=CURRENT_DATE)))
			""";
	private final JdbcTemplate jdbc;
	private final NamedParameterJdbcTemplate named;
	private final DirectoryDataScopeGuard scopes;
	private final FacilityAssetWorkflowAccess reviewers;
	private final WorkflowService workflows;
	private final WorkflowNotificationService notices;

	public FacilityAssetStocktakeService(JdbcTemplate jdbc, DirectoryDataScopeGuard scopes,
			FacilityAssetWorkflowAccess reviewers, @org.springframework.context.annotation.Lazy WorkflowService workflows, WorkflowNotificationService notices) {
		this.jdbc = jdbc;
		this.named = new NamedParameterJdbcTemplate(jdbc);
		this.scopes = scopes;
		this.reviewers = reviewers;
		this.workflows = workflows;
		this.notices = notices;
	}

	public record Publish(String organizationId, String title, String departmentId, String venueId, Instant publishAt) {}
	public enum Result { IN_USE, DAMAGED, OTHER, MISSING }
	public record Observation(String qrToken, String assetId, Result result, String remark) {}

	@Transactional
	public String publish(Publish command, Authentication actor) {
		String organization = scopes.resolveOrganization(actor, command.organizationId());
		String title = required(command.title(), 200, "盘点名称");
		String department = optional(command.departmentId(), 64, "部门");
		String venue = optional(command.venueId(), 64, "场地");
		if (department != null && !exists("SELECT EXISTS(SELECT 1 FROM t_organization_unit WHERE id=? AND org_id=? AND status=1)",
				department, organization)) throw new IllegalArgumentException("部门不属于当前机构或已停用");
		if (venue != null && !exists("SELECT EXISTS(SELECT 1 FROM edu_asset_venue_option WHERE id=? AND ? IN (campus_id,school_id) AND enabled)",
				venue, organization)) throw new IllegalArgumentException("场地不属于当前机构或已停用");
		String id = UUID.randomUUID().toString();
		Instant now = Instant.now();
		Instant publishAt = command.publishAt() == null ? now : command.publishAt();
		jdbc.update("""
				INSERT INTO fm_asset_stocktake(id,organization_id,title,department_id,venue_id,publish_at,created_by,status)
				VALUES (?,?,?,?,?,?,?,'SCHEDULED')
				""", id, organization, title, department, venue, OffsetDateTime.ofInstant(publishAt, ZoneOffset.UTC), actor.getName());
		if (!publishAt.isAfter(now) && !snapshot(id)) throw new IllegalArgumentException("所选范围没有可盘点资产");
		return id;
	}

	@Transactional
	public void publishDue() {
		var due = jdbc.queryForList("""
				SELECT id FROM fm_asset_stocktake WHERE status='SCHEDULED' AND publish_at<=now()
				 ORDER BY publish_at LIMIT 10 FOR UPDATE SKIP LOCKED
				""", String.class);
		for (String id : due) {
			if (!snapshot(id)) {
				jdbc.update("UPDATE fm_asset_stocktake SET status='FAILED',failure_reason='所选范围没有可盘点资产' WHERE id=?", id);
			}
		}
	}

	private boolean snapshot(String id) {
		// Freeze the assets and their grouping in one statement, even while the registry changes.
		int count = jdbc.update("""
				WITH assets AS MATERIALIZED (
				    SELECT a.id,a.asset_code,a.asset_name,a.status,a.department_id,a.department_name,a.venue_id,
				           coalesce(v.path,a.location) AS location
				    FROM fm_asset_stocktake s JOIN fm_asset a ON a.organization_id=s.organization_id
				    LEFT JOIN edu_asset_venue_option v ON v.id=a.venue_id
				    WHERE s.id=? AND a.deleted_at IS NULL AND a.status<>'RETIRED'
				      AND (s.department_id IS NULL OR s.department_id=a.department_id)
				      AND (s.venue_id IS NULL OR s.venue_id=a.venue_id)
				), groups AS (
				    INSERT INTO fm_asset_stocktake_group(id,stocktake_id,department_id,department_name,venue_id,location)
				    SELECT gen_random_uuid()::text,?,department_id,max(department_name),venue_id,
				           CASE WHEN venue_id IS NULL THEN '地点待确认' ELSE max(location) END
				    FROM assets GROUP BY department_id,venue_id
				    RETURNING id,department_id,venue_id
				)
				INSERT INTO fm_asset_stocktake_item(group_id,asset_id,asset_code,asset_name,expected_status)
				SELECT g.id,a.id,a.asset_code,a.asset_name,a.status FROM assets a JOIN groups g
				  ON g.department_id IS NOT DISTINCT FROM a.department_id
				 AND g.venue_id IS NOT DISTINCT FROM a.venue_id
				""", id, id);
		if (count == 0) return false;
		jdbc.update("UPDATE fm_asset_stocktake SET status='ACTIVE',published_at=now() WHERE id=?", id);
		return true;
	}

	@Transactional(readOnly = true)
	public PageView<Map<String, Object>> tasks(String organizationId, String keyword, String status, int page, int size, Authentication actor) {
		var args = search(keyword, status);
		args.addValue("organization", scopes.resolveOrganization(actor, organizationId));
		return page("SELECT s.*", """
				FROM fm_asset_stocktake s WHERE s.organization_id=:organization
				  AND (:status='' OR s.status=:status) AND strpos(lower(s.title),lower(:keyword))>0
				""", "s.created_at DESC,s.id", args, page, size);
	}

	@Transactional(readOnly = true)
	public PageView<Map<String, Object>> groups(String task, String keyword, String status, int page, int size,
			Authentication actor, boolean management) {
		var args = search(keyword, status).addValue("actor", actor.getName());
		String where = """
				FROM fm_asset_stocktake_group g JOIN fm_asset_stocktake s ON s.id=g.stocktake_id
				WHERE (:status='' OR g.status=:status)
				  AND strpos(lower(concat_ws(' ',s.title,g.department_name,g.location,g.claimant)),lower(:keyword))>0
				""";
		if (management) {
			var row = one("SELECT organization_id FROM fm_asset_stocktake WHERE id=?", task);
			scopes.requireOrganization(actor, string(row, "organization_id"));
			where += " AND s.id=:task";
			args.addValue("task", task);
		} else {
			var visible = scopes.visibleOrganizationIds(actor);
			if (visible != null) {
				if (visible.isEmpty()) return new PageView<>(List.of(),0,0,0,10,true,true);
				where += " AND s.organization_id IN (:organizations)";
				args.addValue("organizations", visible);
			}
			where += " AND (g.claimant=:actor OR (g.status='OPEN' AND " + ELIGIBLE + "))";
		}
		return page("""
				SELECT g.*,s.title,s.organization_id,
				    (SELECT r.opinion FROM fm_asset_stocktake_review r WHERE r.group_id=g.id AND r.attempt=g.attempt-1) AS last_opinion,
				    (SELECT count(*) FROM fm_asset_stocktake_item i WHERE i.group_id=g.id) AS item_count,
				    (SELECT count(*) FROM fm_asset_stocktake_observation o WHERE o.group_id=g.id AND o.attempt=g.attempt) AS counted
				""", where, "s.created_at DESC,g.department_name,g.location,g.id", args, page, size);
	}

	@Transactional
	public void claim(String id, Authentication actor) {
		var group = group(id, true);
		checkScope(group, actor);
		if (actor.getName().equals(group.get("claimant"))) return;
		if (!"OPEN".equals(group.get("status")) || !eligible(id, actor.getName())) {
			throw new AccessDeniedException("该子任务已被领取或超出负责范围");
		}
		jdbc.update("UPDATE fm_asset_stocktake_group SET claimant=?,status='COUNTING' WHERE id=?", actor.getName(), id);
	}

	@Transactional(readOnly = true)
	public PageView<Map<String, Object>> items(String id, String keyword, String status, int page, int size,
			Authentication actor, boolean management) {
		var group = groupDetail(id, actor, management);
		return items(id, (int) group.get("attempt"), keyword, status, page, size);
	}

	@Transactional(readOnly = true)
	public Map<String, Object> groupDetail(String id, Authentication actor, boolean management) {
		var group = group(id, false);
		checkScope(group, actor);
		if (!management && !actor.getName().equals(group.get("claimant"))
				&& !("OPEN".equals(group.get("status")) && eligible(id, actor.getName()))) {
			throw new AccessDeniedException("无权查看该子任务");
		}
		return group;
	}

	@Transactional(readOnly = true)
	public Map<String, Object> scan(String id, String token, Authentication actor) {
		requireCounting(group(id, false), actor);
		return scannedItem(id, required(token, 256, "二维码"));
	}

	@Transactional
	public void observe(String id, Observation input, Authentication actor) {
		var group = group(id, true);
		requireCounting(group, actor);
		if (input.result() == null) throw new IllegalArgumentException("请选择盘点结果");
		boolean scanned = input.result() != Result.MISSING;
		String remark = scanned && input.result() == Result.IN_USE ? optional(input.remark(), 500, "备注")
				: required(input.remark(), 500, "异常备注");
		String asset = scanned ? string(scannedItem(id, required(input.qrToken(), 256, "二维码")), "asset_id")
				: string(one("SELECT asset_id FROM fm_asset_stocktake_item WHERE group_id=? AND asset_id=?", id, input.assetId()), "asset_id");
		jdbc.update("""
				WITH changed AS (
				    INSERT INTO fm_asset_stocktake_observation AS current
				        (group_id,asset_id,attempt,result,remark,scan_confirmed,recorded_by)
				    VALUES (?,?,?,?,?,?,?)
				    ON CONFLICT (group_id,asset_id,attempt) DO UPDATE SET result=excluded.result,remark=excluded.remark,
				        scan_confirmed=excluded.scan_confirmed,recorded_at=now(),recorded_by=excluded.recorded_by
				    WHERE (current.result,current.remark,current.scan_confirmed)
				        IS DISTINCT FROM (excluded.result,excluded.remark,excluded.scan_confirmed)
				    RETURNING group_id,asset_id,attempt,result,remark,scan_confirmed,recorded_by,recorded_at
				)
				INSERT INTO fm_asset_stocktake_observation_event
				    (group_id,asset_id,attempt,result,remark,scan_confirmed,recorded_by,recorded_at)
				SELECT * FROM changed
				""", id, asset, group.get("attempt"), input.result().name(), remark, scanned, actor.getName());
		if ("RECOUNT".equals(group.get("status"))) jdbc.update("UPDATE fm_asset_stocktake_group SET status='COUNTING' WHERE id=?", id);
	}

	@Transactional
	public String submit(String id, Authentication actor) {
		var group = group(id, true);
		requireCounting(group, actor);
		if (exists("""
				SELECT EXISTS(SELECT 1 FROM fm_asset_stocktake_item i WHERE i.group_id=? AND NOT EXISTS(
				    SELECT 1 FROM fm_asset_stocktake_observation o WHERE o.group_id=i.group_id AND o.asset_id=i.asset_id AND o.attempt=?))
				""", id, group.get("attempt"))) throw new IllegalStateException("还有资产未盘点，请扫码确认或记录未找到及原因");
		String reviewId = UUID.randomUUID().toString();
		jdbc.update("INSERT INTO fm_asset_stocktake_review(id,group_id,attempt,submitted_by) VALUES (?,?,?,?)",
				reviewId, id, group.get("attempt"), actor.getName());
		jdbc.update("UPDATE fm_asset_stocktake_group SET status='REVIEW' WHERE id=?", id);
		workflows.startByCode(FLOW, reviewId, Map.of(), actor.getName());
		return reviewId;
	}

	@Transactional(readOnly = true)
	public Map<String, Object> reviewDetail(String id, String actor) {
		var value = review(id, false);
		if (!visible(value, actor)) throw new AccessDeniedException("无权查看盘点复核记录");
		return value;
	}

	@Transactional(readOnly = true)
	public PageView<Map<String, Object>> reviewItems(String id, String keyword, String status, int page, int size, String actor) {
		var value = reviewDetail(id, actor);
		return items(string(value, "group_id"), (int) value.get("attempt"), keyword, status, page, size);
	}

	private PageView<Map<String, Object>> items(String id, int attempt, String keyword, String status, int page, int size) {
		var args = search(keyword,status).addValue("id", id).addValue("attempt", attempt);
		return page("SELECT i.*,o.result,o.remark,o.recorded_at,o.recorded_by,o.scan_confirmed", """
				FROM fm_asset_stocktake_item i LEFT JOIN fm_asset_stocktake_observation o
				  ON o.group_id=i.group_id AND o.asset_id=i.asset_id AND o.attempt=:attempt
				WHERE i.group_id=:id AND (:status='' OR coalesce(o.result,'PENDING')=:status)
				  AND strpos(lower(concat_ws(' ',i.asset_code,i.asset_name,o.remark)),lower(:keyword))>0
				""", "i.asset_code,i.asset_id", args, page, size);
	}

	Map<String, Object> review(String id, boolean lock) {
		return one("""
				SELECT r.*,g.claimant,g.stocktake_id,g.department_name,g.location,g.status AS group_status,
				    s.organization_id,s.title,r.submitted_by AS requested_by,NULL AS destination_id
				FROM fm_asset_stocktake_review r JOIN fm_asset_stocktake_group g ON g.id=r.group_id
				JOIN fm_asset_stocktake s ON s.id=g.stocktake_id WHERE r.id=?
				""" + (lock ? " FOR UPDATE OF r" : ""), id);
	}

	boolean visible(Map<String, Object> value, String username) {
		if (username.equals(value.get("submitted_by"))) {
			var organizations = scopes.visibleOrganizationIds(username);
			return organizations == null || organizations.contains(value.get("organization_id"));
		}
		return reviewers.canReview(value, username);
	}

	void started(String instance, String actor, List<String> candidates, Map<String, Object> value) {
		jdbc.update("UPDATE fm_asset_stocktake_review SET workflow_instance_id=? WHERE id=?", instance, value.get("id"));
		notices.enqueueUserEvents("FACILITY_STOCKTAKE_REVIEW", string(value, "id"), candidates,
				"待复核资产盘点", string(value, "title"), "stocktake-review");
	}

	void decide(String instance, String status, String actor, String opinion) {
		var row = one("SELECT id FROM fm_asset_stocktake_review WHERE workflow_instance_id=?", instance);
		var value = review(string(row,"id"), true);
		if (!"PENDING".equals(value.get("status"))) throw new IllegalStateException("本轮盘点已复核");
		jdbc.update("UPDATE fm_asset_stocktake_review SET status=?,reviewer=?,opinion=?,decided_at=now() WHERE id=?",
				status, actor, opinion, row.get("id"));
		if ("APPROVED".equals(status)) {
			// Serialize final group completion so concurrent approvals cannot leave the parent active.
			one("SELECT id FROM fm_asset_stocktake WHERE id=? FOR UPDATE", value.get("stocktake_id"));
			// Update the last approved physical observation without changing the asset lifecycle state.
			jdbc.update("""
					UPDATE fm_asset a SET last_stocktake_result=o.result,last_stocktake_at=o.recorded_at
					FROM fm_asset_stocktake_observation o
					WHERE o.group_id=? AND o.attempt=? AND o.asset_id=a.id AND a.organization_id=?
					  AND a.deleted_at IS NULL AND (a.last_stocktake_at IS NULL OR a.last_stocktake_at<=o.recorded_at)
					""", value.get("group_id"), value.get("attempt"), value.get("organization_id"));
			recordApprovedRound(string(row,"id"));
			jdbc.update("UPDATE fm_asset_stocktake_group SET status='APPROVED' WHERE id=?", value.get("group_id"));
			jdbc.update("""
					UPDATE fm_asset_stocktake s SET status='COMPLETED' WHERE s.id=? AND NOT EXISTS(
					    SELECT 1 FROM fm_asset_stocktake_group g WHERE g.stocktake_id=s.id AND g.status<>'APPROVED')
					""", value.get("stocktake_id"));
		} else {
			jdbc.update("UPDATE fm_asset_stocktake_group SET status='RECOUNT',attempt=attempt+1 WHERE id=?", value.get("group_id"));
		}
	}

	private void recordApprovedRound(String reviewId) {
		jdbc.update("""
				INSERT INTO fm_asset_stocktake_difference(review_id,asset_id)
				SELECT r.id,o.asset_id FROM fm_asset_stocktake_review r
				JOIN fm_asset_stocktake_observation o ON o.group_id=r.group_id AND o.attempt=r.attempt
				WHERE r.id=? AND r.status='APPROVED' AND o.result IN ('DAMAGED','MISSING','OTHER')
				ON CONFLICT (review_id,asset_id) DO NOTHING
				""", reviewId);
	}

	private Map<String, Object> group(String id, boolean lock) {
		return one(GROUP + " WHERE g.id=?" + (lock ? " FOR UPDATE OF g" : ""), id);
	}

	private Map<String, Object> scannedItem(String group, String token) {
		return one("""
				SELECT i.asset_id,i.asset_code,i.asset_name,i.expected_status FROM fm_asset_stocktake_item i
				JOIN fm_asset a ON a.id=i.asset_id AND a.deleted_at IS NULL
				JOIN fm_asset_stocktake_group g ON g.id=i.group_id
				JOIN fm_asset_stocktake s ON s.id=g.stocktake_id AND a.organization_id=s.organization_id
				WHERE i.group_id=? AND a.qr_token=?
				""", group, token);
	}

	private boolean eligible(String group, String actor) {
		return Boolean.TRUE.equals(named.queryForObject("SELECT EXISTS(" + GROUP
				+ " WHERE g.id=:id AND " + ELIGIBLE + ")", Map.of("id",group,"actor",actor), Boolean.class));
	}

	private void requireCounting(Map<String, Object> group, Authentication actor) {
		checkScope(group, actor);
		if (!actor.getName().equals(group.get("claimant"))) throw new AccessDeniedException("请先领取该盘点子任务");
		if (!List.of("COUNTING","RECOUNT").contains(group.get("status"))) throw new IllegalStateException("当前状态不能登记盘点结果");
	}

	private void checkScope(Map<String, Object> row, Authentication actor) {
		scopes.requireOrganization(actor, string(row, "organization_id"));
	}

	private boolean exists(String sql, Object... values) {
		return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, values));
	}

	private Map<String, Object> one(String sql, Object... values) {
		return jdbc.queryForList(sql, values).stream().findFirst()
				.orElseThrow(() -> new IllegalArgumentException("记录不存在，或该资产不在本次盘点范围内"));
	}

	private static org.springframework.jdbc.core.namedparam.MapSqlParameterSource search(String keyword, String status) {
		return new org.springframework.jdbc.core.namedparam.MapSqlParameterSource()
				.addValue("keyword", Objects.toString(keyword, "").strip()).addValue("status", Objects.toString(status, ""));
	}

	private PageView<Map<String, Object>> page(String select, String where, String order,
			org.springframework.jdbc.core.namedparam.MapSqlParameterSource args, int page, int size) {
		int limit = Math.clamp(size,1,100);
		int number = Math.max(page,0);
		long total = named.queryForObject("SELECT count(*) " + where,args,Long.class);
		int pages = (int) ((total+limit-1)/limit);
		args.addValue("limit",limit).addValue("offset",(long)number*limit);
		var rows = named.queryForList(select + " " + where + " ORDER BY " + order + " LIMIT :limit OFFSET :offset",args);
		return new PageView<>(rows,total,pages,number,limit,number==0,number>=pages-1);
	}

	static String string(Map<String, Object> map, String field) { return Objects.toString(map.get(field), ""); }

	static String required(String value, int max, String label) {
		String result = optional(value,max,label);
		if (result == null) throw new IllegalArgumentException("请填写" + label);
		return result;
	}

	private static String optional(String value, int max, String label) {
		if (value == null || value.isBlank()) return null;
		String trimmed = value.strip();
		if (trimmed.length()>max) throw new IllegalArgumentException(label + "过长");
		return trimmed;
	}
}
