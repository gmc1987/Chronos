package com.chronos.facility.service;

import static com.chronos.facility.service.FacilityAssetIssueService.required;
import static com.chronos.facility.service.FacilityAssetIssueService.str;

import com.chronos.commons.model.PageView;
import com.chronos.facility.dao.FacilityAssetRepository;
import com.chronos.security.DirectoryDataScopeGuard;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityAssetStocktakeDifferenceService {
	private static final String SELECT = """
			SELECT d.*,s.title AS stocktake_title,s.organization_id,s.id AS stocktake_id,g.location AS expected_location,
			    g.venue_id AS expected_venue_id,i.asset_code,i.asset_name,r.attempt,r.workflow_instance_id,
			    o.result,o.remark,o.recorded_by,o.recorded_at,r.decided_at AS reviewed_at,w.status AS work_status
			""";

	private static final String SOURCE = """
			FROM fm_asset_stocktake_difference d
			JOIN fm_asset_stocktake_review r ON r.id=d.review_id
			JOIN fm_asset_stocktake_group g ON g.id=r.group_id
			JOIN fm_asset_stocktake s ON s.id=g.stocktake_id
			JOIN fm_asset_stocktake_item i ON i.group_id=g.id AND i.asset_id=d.asset_id
			JOIN fm_asset_stocktake_observation o ON o.group_id=g.id AND o.asset_id=d.asset_id AND o.attempt=r.attempt
			LEFT JOIN fm_asset_maintenance_order w ON w.id=d.work_order_id
			""";

	private final JdbcTemplate jdbc;
	private final NamedParameterJdbcTemplate named;
	private final DirectoryDataScopeGuard scope;
	private final FacilityAssetOwnershipService ownership;
	private final FacilityAssetRepository assets;
	private final FacilityAssetOperationGuard operations;
	private final FacilityAssetMaintenanceOrderService maintenance;

	public FacilityAssetStocktakeDifferenceService(JdbcTemplate jdbc, DirectoryDataScopeGuard scope,
			FacilityAssetOwnershipService ownership, FacilityAssetRepository assets,
			FacilityAssetOperationGuard operations, FacilityAssetMaintenanceOrderService maintenance) {
		this.jdbc = jdbc;
		this.named = new NamedParameterJdbcTemplate(jdbc);
		this.scope = scope;
		this.ownership = ownership;
		this.assets = assets;
		this.operations = operations;
		this.maintenance = maintenance;
	}

	public enum Resolution { REPAIR_COMPLETED, NO_REPAIR_REQUIRED, FOUND, CONFIRMED_MISSING, VENUE_CORRECTED, REVIEWED }
	public record Closure(Resolution resolution, String note, String venueId, String locationRemark) {}


	@Transactional(readOnly = true)
	public PageView<Map<String,Object>> page(String organization, String stocktake, String keyword, String result,
			String status, int page, int size, Authentication actor) {
		var args = new MapSqlParameterSource().addValue("organization",scope.resolveOrganization(actor,organization))
				.addValue("stocktake",stocktake == null ? "" : stocktake).addValue("result",result == null ? "" : result);
		return FacilityAssetPage.query(named,SELECT,SOURCE + """
				WHERE s.organization_id=:organization AND (:stocktake='' OR s.id=:stocktake)
				  AND (:result='' OR o.result=:result) AND (:status='' OR d.status=:status)
				  AND strpos(lower(concat_ws(' ',s.title,i.asset_code,i.asset_name,o.remark)),lower(:keyword))>0
				""","r.decided_at DESC,d.id",args,keyword,status,page,size);
	}

	@Transactional(readOnly = true)
	public Map<String,Object> detail(String id, Authentication actor) {
		return row(id,actor,false);
	}

	@Transactional(readOnly = true)
	public PageView<Map<String,Object>> history(String id, String keyword, int page, int size, Authentication actor) {
		row(id,actor,false);
		return FacilityAssetPage.query(named,"SELECT e.*", """
				FROM fm_asset_stocktake_difference_event e WHERE e.difference_id=:id
				  AND strpos(lower(concat_ws(' ',e.actor,e.note,e.before_location,e.after_location)),lower(:keyword))>0
				""","e.id DESC",new MapSqlParameterSource("id",id),keyword,"",page,size);
	}

	@Transactional
	public String repair(String id, String note, Authentication actor) {
		var row = row(id,actor,true);
		requireOpen(row);
		if (!"DAMAGED".equals(row.get("result"))) throw new IllegalStateException("仅损坏差异可直接转维保");
		if (row.get("work_order_id") != null && !"CANCELLED".equals(row.get("work_status"))) {
			return str(row,"work_order_id");
		}
		String reason = required(note, 1500, "维保说明");
		String asset = str(row,"asset_id");
		String org = str(row,"organization_id");
		requireCurrentAsset(row);
		String order = jdbc.queryForList("""
				SELECT id FROM fm_asset_maintenance_order
				WHERE organization_id=? AND asset_id=? AND status NOT IN ('COMPLETED','CANCELLED')
				""",String.class,org,asset).stream().findFirst().orElse(null);
		if (order == null) {
			order = maintenance.create(new FacilityAssetMaintenanceOrderService.Create(org,asset,
					"盘点损坏维保 · " + row.get("asset_code"),reason),actor);
		}
		jdbc.update("UPDATE fm_asset_stocktake_difference SET work_order_id=?,status='IN_PROGRESS' WHERE id=?",order,id);
		event(id,"LINK_REPAIR",actor,reason,order,null,null);
		return order;
	}

	@Transactional
	public void resolve(String id, Closure command, Authentication actor) {
		var row = row(id,actor,true);
		requireOpen(row);
		Resolution resolution = command.resolution();
		if (resolution == null) throw new IllegalArgumentException("请选择差异处置结果");
		String note = required(command.note(),2000,"处置说明");
		String result = str(row,"result");
		String workState = str(row,"work_status");
		boolean allowed = switch (resolution) {
			case REPAIR_COMPLETED -> "DAMAGED".equals(result) && "COMPLETED".equals(workState);
			case NO_REPAIR_REQUIRED -> "DAMAGED".equals(result) && (workState.isEmpty() || "CANCELLED".equals(workState));
			case FOUND, CONFIRMED_MISSING -> "MISSING".equals(result);
			case VENUE_CORRECTED -> "OTHER".equals(result) || ("MISSING".equals(result) && workState.isEmpty());
			case REVIEWED -> "OTHER".equals(result);
		};
		if (!allowed) throw new IllegalStateException("处置结果与原差异或当前维保状态不匹配");
		String before = null;
		String after = null;
		if (resolution == Resolution.VENUE_CORRECTED) {
			var asset = requireCurrentAsset(row);
			operations.requireAvailable(asset.getId(),true);
			String org = str(row,"organization_id");
			String venue = required(command.venueId(),64,"实物存放场地");
			var option = ownership.venue(org,venue,true)
					.orElseThrow(() -> new IllegalArgumentException("场地未启用或超出当前机构范围"));
			String currentVenue = asset.getDetails() == null ? null : asset.getDetails().getVenueId();
			if (!java.util.Objects.equals(row.get("expected_venue_id"),currentVenue)) {
				throw new IllegalStateException("盘点后资产场地已变化，请核对当前台账再处理");
			}
			if (venue.equals(currentVenue)) throw new IllegalArgumentException("请选择与当前台账不同的场地");
			String remark = command.locationRemark() == null || command.locationRemark().isBlank() ? null
					: required(command.locationRemark(),300,"位置备注");
			before = asset.getVenuePath() == null ? asset.getLocation() : asset.getVenuePath();
			after = option.name();
			jdbc.update("""
					UPDATE fm_asset SET venue_id=?,location=?,location_remark=?,row_version=row_version+1,
					    last_update_by=?,last_update_time=now() WHERE id=?
					""",venue,after,remark,actor.getName(),asset.getId());
		}
		jdbc.update("""
				UPDATE fm_asset_stocktake_difference
				SET status='CLOSED',resolution=?,resolved_by=?,resolved_at=now() WHERE id=?
				""",resolution.name(),actor.getName(),id);
		event(id,resolution.name(),actor,note,(String) row.get("work_order_id"),before,after);
	}

	private com.chronos.facility.model.FacilityAsset requireCurrentAsset(Map<String,Object> row) {
		return assets.findActiveForUpdate(str(row,"asset_id"))
				.filter(asset -> asset.getOrganizationId().equals(row.get("organization_id")))
				.orElseThrow(() -> new IllegalStateException("资产已归档或调出，无法直接变更原机构台账"));
	}

	private Map<String,Object> row(String id, Authentication actor, boolean lock) {
		var result = jdbc.queryForList(SELECT + SOURCE + " WHERE d.id=?" + (lock ? " FOR UPDATE OF d" : ""),id)
				.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("盘点差异不存在"));
		scope.requireOrganization(actor,str(result,"organization_id"));
		return result;
	}

	private static void requireOpen(Map<String,Object> row) {
		if ("CLOSED".equals(row.get("status"))) throw new IllegalStateException("该差异已经结案");
	}

	private void event(String id, String action, Authentication actor, String note, String work, String before, String after) {
		jdbc.update("""
				INSERT INTO fm_asset_stocktake_difference_event(difference_id,action,actor,note,work_order_id,before_location,after_location)
				VALUES (?,?,?,?,?,?,?)
				""",id,action,actor.getName(),note,work,before,after);
	}
}
