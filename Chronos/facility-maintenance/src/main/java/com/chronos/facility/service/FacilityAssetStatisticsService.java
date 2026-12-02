package com.chronos.facility.service;

import com.chronos.commons.model.PageView;
import com.chronos.security.DirectoryDataScopeGuard;
import java.util.Map;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityAssetStatisticsService {
	public enum Dimension {
		SCHOOL("coalesce(school.id,own.id)", "coalesce(school.organization_name,own.organization_name)"),
		DEPARTMENT("coalesce(a.department_id,a.department_name,'')", "coalesce(d.organization_unit_name,a.department_name,'未分配部门')"),
		VENUE("coalesce(a.venue_id,'')", "coalesce(v.path,'地点待确认')"),
		CATEGORY("a.category","a.category"),
		SOURCE("a.asset_source","a.asset_source"),
		STATUS("a.status","a.status");

		private final String key;
		private final String label;

		Dimension(String key, String label) {
			this.key = key;
			this.label = label;
		}
	}

	public record Filters(String organizationId, String category, String source, String status, String keyword) {}
	public record Summary(Map<String,Object> totals, PageView<Map<String,Object>> groups) {}
	public record Drill(Dimension dimension, String key) {}
	private record QueryScope(String sql, MapSqlParameterSource args) {}
	public enum SortMetric { ASSET_COUNT, ASSET_CATEGORY_COUNT, ASSET_VALUE }
	private static final String COUNTS = """
			count(*) AS asset_count,coalesce(sum(asset_value),0) AS asset_value,
			count(DISTINCT nullif(btrim(category),'')) AS asset_category_count,
			count(*) FILTER (WHERE status='IN_SERVICE') AS in_service,
			count(*) FILTER (WHERE status='UNDER_REPAIR') AS in_repair,
			count(*) FILTER (WHERE status='RETIRED') AS retired,
			count(*) FILTER (WHERE venue_id IS NULL) AS location_unconfirmed,
			count(*) FILTER (WHERE last_stocktake_at IS NULL) AS never_counted,
			count(*) FILTER (WHERE last_stocktake_result='MISSING') AS last_count_missing,
			count(*) FILTER (WHERE open_difference) AS open_difference_assets
			""";
	private static final String DETAILS = """
			 SELECT id, asset_code, asset_name, school_name, department_name, venue_path,
			        category, status, asset_source, asset_value
			""";
	private final NamedParameterJdbcTemplate jdbc;
	private final DirectoryDataScopeGuard scopes;

	public FacilityAssetStatisticsService(NamedParameterJdbcTemplate jdbc, DirectoryDataScopeGuard scopes) {
		this.jdbc = jdbc;
		this.scopes = scopes;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Summary statistics(Filters filter, Dimension dimension, int page, int size, Authentication actor) {
		return statistics(filter, dimension, null, SortMetric.ASSET_COUNT, false, null, page, size, actor);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Summary statistics(Filters filter, Dimension dimension, Dimension second, SortMetric sort,
			boolean ascending, Integer top, int page, int size, Authentication actor) {
		return summarize(scope(filter, dimension, second, null, null, actor), sort, ascending, top, page, size);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public Summary breakdown(Filters filter, Drill first, Dimension dimension, SortMetric sort,
			int page, int size, Authentication actor) {
		return summarize(scope(filter, dimension, null, first, null, actor), sort, false, null, page, size);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public PageView<Map<String,Object>> details(Filters filter, Drill first, Drill second, String detailKeyword,
			int page, int size, Authentication actor) {
		QueryScope scope = scope(filter, null, null, first, second, actor);
		var args = scope.args().addValue("detailKeyword", text(detailKeyword));
		String detailScope = " FROM scoped WHERE strpos(lower(concat_ws(' ',asset_code,asset_name,venue_path,location)),lower(:detailKeyword))>0";
		long count = jdbc.queryForObject(scope.sql() + " SELECT count(*)" + detailScope, args, Long.class);
		int limit = Math.clamp(size, 1, 100);
		int number = Math.max(page, 0);
		int pages = (int) ((count + limit - 1) / limit);
		args.addValue("offset", (long) number * limit).addValue("limit", limit);
		var assets = jdbc.queryForList(scope.sql() + DETAILS + detailScope + " ORDER BY asset_code,id LIMIT :limit OFFSET :offset", args);
		return new PageView<>(assets, count, pages, number, limit, number == 0, number >= pages - 1);
	}

	List<Map<String, Object>> exportGroups(Filters filters, Dimension dimension, Authentication actor) {
		QueryScope scope = scope(filters, dimension, null, null, null, actor);
		return jdbc.queryForList(scope.sql() + " SELECT group_key,min(group_label) AS group_label," + COUNTS
				+ " FROM scoped GROUP BY group_key ORDER BY asset_count DESC,group_key", scope.args());
	}

	void exportDetails(Filters filters, Authentication actor, Consumer<Map<String, Object>> writer) {
		QueryScope scope = scope(filters, null, null, null, null, actor);
		var mapper = new ColumnMapRowMapper();
		jdbc.execute(scope.sql() + DETAILS + " FROM scoped ORDER BY asset_code,id", scope.args(), statement -> {
			statement.setFetchSize(500);
			try (var rows = statement.executeQuery()) {
				int index = 0;
				while (rows.next()) {
					writer.accept(mapper.mapRow(rows, index++));
				}
			}
			return null;
		});
	}

	private QueryScope scope(Filters filter, Dimension dimension, Dimension second, Drill firstDrill,
			Drill secondDrill, Authentication actor) {
		if (filter == null) {
			throw new IllegalArgumentException("缺少资产统计范围");
		}
		var visible = scopes.visibleOrganizationIds(actor);
		var args = new MapSqlParameterSource()
				.addValue("organization",text(filter.organizationId())).addValue("category",text(filter.category()))
				.addValue("source",text(filter.source())).addValue("status",text(filter.status()))
				.addValue("keyword",text(filter.keyword()));
		if (!text(filter.organizationId()).isEmpty()) scopes.requireOrganization(actor, text(filter.organizationId()));
		String access = "";
		if (visible != null) {
			access = visible.isEmpty() ? " AND false" : " AND a.organization_id IN (:visible)";
			if (!visible.isEmpty()) args.addValue("visible",visible);
		}
		String scoped = """
				WITH scoped AS (
				    SELECT a.id,a.asset_code,a.asset_name,a.category,a.asset_source,a.location,
				           coalesce(school.organization_name,own.organization_name) AS school_name,
				           coalesce(d.organization_unit_name,a.department_name,'未分配部门') AS department_name,
				           coalesce(v.path,a.location) AS venue_path,
				           a.asset_value,a.status,a.last_stocktake_result,a.last_stocktake_at,a.venue_id,
				           %s AS group_key,%s AS group_label,
				           %s AS second_key,%s AS second_label,
				           EXISTS(SELECT 1 FROM fm_asset_stocktake_difference diff
				               JOIN fm_asset_stocktake_review r ON r.id=diff.review_id
				               JOIN fm_asset_stocktake_group g ON g.id=r.group_id
				               JOIN fm_asset_stocktake task ON task.id=g.stocktake_id AND task.organization_id=a.organization_id
				               WHERE diff.asset_id=a.id AND diff.status<>'CLOSED') AS open_difference
				    FROM fm_asset a JOIN t_organization own ON own.id=a.organization_id
				    LEFT JOIN t_organization school ON own.organization_type='CAMPUS' AND school.id=own.parent_org_id
				                                    AND school.organization_type='SCHOOL'
				    LEFT JOIN t_organization_unit d ON d.id=a.department_id AND d.org_id=a.organization_id
				    LEFT JOIN edu_asset_venue_option v ON v.id=a.venue_id
				    WHERE a.deleted_at IS NULL
				      AND (:organization='' OR a.organization_id=:organization OR school.id=:organization)
				      AND (:category='' OR a.category=:category)
				      AND (:source='' OR a.asset_source=:source)
				      AND (:status='' OR a.status=:status)
				      AND strpos(lower(concat_ws(' ',a.asset_code,a.asset_name,v.path,a.location)),lower(:keyword))>0
				""".formatted(
					dimension == null ? "''::text" : dimension.key,
					dimension == null ? "''::text" : dimension.label,
					second == null ? "''::text" : second.key,
					second == null ? "''::text" : second.label) + access
					+ drillCondition(firstDrill, "firstDrill", args) + drillCondition(secondDrill, "secondDrill", args) + ")";
		return new QueryScope(scoped, args);
	}

	private String drillCondition(Drill drill, String parameter, MapSqlParameterSource args) {
		if (drill == null) {
			return "";
		}
		args.addValue(parameter, drill.key() == null ? "" : drill.key());
		return " AND coalesce((" + drill.dimension().key + "),'') = :" + parameter;
	}

	private Summary summarize(QueryScope scope, SortMetric sort, boolean ascending, Integer top, int page, int size) {
		String scoped = scope.sql();
		var args = scope.args();
		var totals = jdbc.queryForMap(scoped + " SELECT " + COUNTS + " FROM scoped",args);
		long groupCount = jdbc.queryForObject(scoped + " SELECT count(*) FROM (SELECT group_key,second_key FROM scoped GROUP BY group_key,second_key) groups", args, Long.class);
		if (top != null) {
			groupCount = Math.min(groupCount, top);
		}
		int limit = Math.clamp(size,1,100);
		int number = Math.max(page,0);
		int pages = (int) ((groupCount+limit-1)/limit);
		long offset = (long) number * limit;
		args.addValue("offset", offset).addValue("limit", Math.max(0, Math.min(limit, groupCount - offset)));
		// Column and direction come from server-side choices, and filters remain bound parameters.
		String orderColumn = switch (sort) {
			case ASSET_CATEGORY_COUNT -> "asset_category_count";
			case ASSET_VALUE -> "asset_value";
			case ASSET_COUNT -> "asset_count";
			case null -> "asset_count";
		};
		String order = orderColumn + (ascending ? " ASC" : " DESC");
		var groups = jdbc.queryForList(scoped + " SELECT group_key,min(group_label) AS group_label,"
				+ "second_key,min(second_label) AS second_label," + COUNTS
				+ " FROM scoped GROUP BY group_key,second_key ORDER BY " + order
				+ ",group_key,second_key LIMIT :limit OFFSET :offset", args);
		return new Summary(totals,new PageView<>(groups,groupCount,pages,number,limit,number==0,number>=pages-1));
	}

	private static String text(String value) {
		return value == null ? "" : value.strip();
	}
}
