package com.chronos.facility.service;

import com.chronos.commons.model.PageView;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityGovernanceQueryService {
	private final NamedParameterJdbcTemplate jdbc;

	public FacilityGovernanceQueryService(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public enum Ledger {
		MAINTENANCE("""
				p.id, p.plan_name AS "planName", a.asset_name AS "assetName", a.asset_code AS "assetCode",
				p.interval_days AS "intervalDays", p.next_due_date AS "nextDueDate",
				p.assigned_username AS "assignedUsername", p.checklist, p.status
				""", "fm_preventive_plan p JOIN fm_asset a ON a.id=p.asset_id", "a.organization_id",
				"p.status", "p.plan_name, a.asset_name, a.asset_code, p.assigned_username", "p.next_due_date,p.id"),
		INVENTORY("""
				t.id, m.material_name AS "materialName", m.material_code AS "materialCode",
				t.transaction_type AS "transactionType", t.quantity, t.before_quantity AS "beforeQuantity",
				t.after_quantity AS "afterQuantity", t.reason, t.operator_username AS "operatorUsername", t.create_time AS "createTime"
				""", "fm_inventory_transaction t JOIN fm_material m ON m.id=t.material_id", "m.organization_id",
				"t.transaction_type", "m.material_name, m.material_code, t.reason, t.operator_username", "t.create_time DESC,t.id"),
		INCIDENTS("""
				s.id, s.occurred_at AS "occurredAt", s.severity, a.asset_name AS "assetName",
				s.description, s.emergency_action AS "emergencyAction", s.status
				""", "fm_safety_incident s LEFT JOIN fm_asset a ON a.id=s.asset_id", "s.organization_id",
				"s.status", "s.description, s.emergency_action, a.asset_name, a.asset_code", "s.occurred_at DESC,s.id");

		private final String columns;
		private final String table;
		private final String organization;
		private final String state;
		private final String searchFields;
		private final String order;

		Ledger(String columns, String table, String organization, String state, String searchFields, String order) {
			this.columns = columns;
			this.table = table;
			this.organization = organization;
			this.state = state;
			this.searchFields = searchFields;
			this.order = order;
		}
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public PageView<Map<String, Object>> page(Ledger ledger, String organization, String keyword, String status, int page, int size) {
		var where = new StringBuilder(" FROM ").append(ledger.table).append(" WHERE ").append(ledger.organization).append("=:organization");
		var args = new HashMap<String, Object>();
		args.put("organization", organization);
		if (keyword != null && !keyword.isBlank()) {
			where.append(" AND lower(concat_ws(' ', ").append(ledger.searchFields).append(")) LIKE :keyword ESCAPE '!'");
			args.put("keyword", FacilityAssetRegistryService.contains(keyword.strip().toLowerCase(Locale.ROOT)));
		}
		if (status != null && !status.isBlank()) {
			where.append(" AND ").append(ledger.state).append("=:status");
			args.put("status", status.strip());
		}
		int number = Math.max(page, 0);
		int limit = Math.clamp(size, 1, 100);
		long count = jdbc.queryForObject("SELECT count(*)" + where, args, Long.class);
		args.put("offset", (long) number * limit);
		args.put("limit", limit);
		var rows = jdbc.queryForList("SELECT " + ledger.columns + where + " ORDER BY " + ledger.order + " OFFSET :offset LIMIT :limit", args);
		int pages = (int) Math.min(Integer.MAX_VALUE, (count + limit - 1) / limit);
		return new PageView<>(rows, count, pages, number, limit, number == 0, number >= pages - 1);
	}
}
