package com.chronos.facility.service;

import com.chronos.commons.model.PageView;
import com.chronos.facility.model.FacilityAssetDetails;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FacilityAssetOwnershipService {
	private static final String VENUES = """
			 FROM edu_asset_venue_option v WHERE :organization IN (v.campus_id, v.school_id)
			""";
	private final NamedParameterJdbcTemplate jdbc;

	public FacilityAssetOwnershipService(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public record Option(String id, String name, String code) { }
	public enum Kind { DEPARTMENT, POSITION, EMPLOYEE, ACCOUNT, VENUE }

	@Transactional(readOnly = true)
	public PageView<Option> options(String organization, Kind kind, String departmentId, String positionId,
			String keyword, int page, int size) {
		var args = parameters(organization, departmentId, positionId);
		var source = new StringBuilder(source(kind, departmentId, positionId));
		if (keyword != null && !keyword.isBlank()) {
			args.put("keyword", FacilityAssetRegistryService.contains(keyword.strip().toLowerCase(Locale.ROOT)));
			source.append(" AND lower(concat_ws(' ', item.name, item.code)) LIKE :keyword ESCAPE '!'");
		}
		int number = Math.max(0, page);
		int limit = Math.clamp(size, 1, 50);
		long total = jdbc.queryForObject("SELECT count(*)" + source, args, Long.class);
		args.put("offset", (long) number * limit);
		args.put("limit", limit);
		var rows = jdbc.query("SELECT item.id,item.name,item.code" + source + " ORDER BY item.name,item.id OFFSET :offset LIMIT :limit",
				args, (rs, row) -> new Option(rs.getString("id"), rs.getString("name"), rs.getString("code")));
		int pages = (int) Math.min(Integer.MAX_VALUE, (total + limit - 1) / limit);
		return new PageView<>(rows, total, pages, number, limit, number == 0, number >= pages - 1);
	}

	java.util.Optional<Option> venue(String organization, String id, boolean activeOnly) {
		var sql = "SELECT v.id,v.path AS name,v.code" + VENUES + " AND v.id=:id";
		return jdbc.query(sql + (activeOnly ? " AND v.enabled" : ""),
				Map.of("organization", organization, "id", id),
				(rs, row) -> new Option(rs.getString("id"), rs.getString("name"), rs.getString("code")))
				.stream().findFirst();
	}

	java.util.Optional<Option> matchVenue(String organization, String value, boolean codeOnly) {
		var exactMatch = codeOnly ? "lower(v.code)=lower(:value)" : """
				(lower(:value) IN (lower(v.code),lower(v.room_name))
				  OR regexp_replace(lower(:value), '[[:space:]]*/[[:space:]]*', '/', 'g') IN
				    (replace(lower(v.path), ' / ', '/'),replace(lower(v.number_path), ' / ', '/'),
				     replace(lower(v.name_path), ' / ', '/')))
				""";
		var rows = jdbc.query("SELECT v.id,v.path AS name,v.code" + VENUES + " AND v.enabled AND " + exactMatch + " LIMIT 2",
				Map.of("organization", organization, "value", value.strip()),
				(rs, row) -> new Option(rs.getString("id"), rs.getString("name"), rs.getString("code")));
		return rows.size() == 1 ? java.util.Optional.of(rows.getFirst()) : java.util.Optional.empty();
	}

	Option activeAccount(String organization, String department, String employee) {
		var args = parameters(organization, department, null);
		args.put("id", employee);
		return jdbc.query("""
				SELECT item.id, item.name,
				    (SELECT u.username FROM t_admin_user u WHERE u.employee_id=item.id AND u.status=1
				     AND NOT coalesce(u.account_locked,false)) AS username
				""" + source(Kind.ACCOUNT, department, null) + " AND item.id=:id", args,
				(row, index) -> new Option(row.getString("id"), row.getString("name"), row.getString("username")))
				.stream().findFirst().orElseThrow(() -> new IllegalArgumentException("请选择本机构在岗且已开通有效账号的教职工"));
	}

	record IntakeOwnership(String employeeId, String employeeName, String departmentId,
			String departmentName, String positionId, String positionName) {

		void applyTo(FacilityAssetDetails details) {
			details.setCustodianEmployeeId(employeeId);
			details.setCustodianName(employeeName);
			details.setDepartmentId(departmentId);
			details.setDepartmentName(departmentName);
			details.setCustodianPositionId(positionId);
			details.setCustodianPosition(positionName);
		}
	}

	IntakeOwnership requireIntakeOwnership(String organization, String actor) {
		// Limit ownership to an active primary appointment within the selected organization.
		var matches = jdbc.query("""
				SELECT e.id AS employee_id, e.employee_name, d.id AS department_id, d.organization_unit_name,
				       p.id AS position_id, p.position_name
				FROM t_admin_user u
				JOIN t_iam_employee e ON e.id=u.employee_id AND e.employment_status='ACTIVE'
				JOIN t_employee_assignment a ON a.employee_id=e.id AND a.organization_id=:organization
				    AND a.status=1 AND a.primary_assignment
				    AND (a.effective_from IS NULL OR a.effective_from<=CURRENT_DATE)
				    AND (a.effective_to IS NULL OR a.effective_to>=CURRENT_DATE)
				JOIN t_organization_unit d ON d.id=a.organization_unit_id AND d.org_id=a.organization_id AND d.status=1
				JOIN t_position p ON p.id=a.position_id AND p.organization_id=a.organization_id AND p.status=1
				WHERE u.username=:username AND u.status=1
				LIMIT 2
				""", Map.of("username", actor, "organization", organization),
				(row, index) -> new IntakeOwnership(row.getString("employee_id"), row.getString("employee_name"),
						row.getString("department_id"), row.getString("organization_unit_name"),
						row.getString("position_id"), row.getString("position_name")));
		if (matches.isEmpty()) {
			throw new IllegalArgumentException("当前账号在所选机构没有完整的有效主任职，请联系管理员检查教职工绑定、所属部门和岗位");
		}
		if (matches.size() != 1) {
			throw new IllegalArgumentException("当前账号在所选机构有多条有效主任职，请联系管理员更正后重试");
		}
		return matches.getFirst();
	}

	void apply(String organization, FacilityAssetDetails previous, FacilityAssetDetails details) {
		String department = normalized(details.getDepartmentId());
		String position = normalized(details.getCustodianPositionId());
		String employee = normalized(details.getCustodianEmployeeId());
		details.setDepartmentId(department);
		details.setCustodianPositionId(position);
		details.setCustodianEmployeeId(employee);
		String previousDepartment = previous == null ? null : previous.getDepartmentId();
		String previousPosition = previous == null ? null : previous.getCustodianPositionId();
		String previousEmployee = previous == null ? null : previous.getCustodianEmployeeId();

		setLabel(organization, Kind.DEPARTMENT, department, previousDepartment, previous == null ? null : previous.getDepartmentName(),
				null, null, false, details::setDepartmentName);
		setLabel(organization, Kind.POSITION, position, previousPosition, previous == null ? null : previous.getCustodianPosition(),
				null, null, false, details::setCustodianPosition);
		setLabel(organization, Kind.EMPLOYEE, employee, previousEmployee, previous == null ? null : previous.getCustodianName(),
				department, position, !Objects.equals(department, previousDepartment) || !Objects.equals(position, previousPosition),
				details::setCustodianName);
	}

	private void setLabel(String organization, Kind kind, String selected, String previousId, String previousName,
			String department, String position, boolean dependentChanged, Consumer<String> setter) {
		if (selected == null) {
			setter.accept(previousId == null ? previousName : null);
			return;
		}
		if (Objects.equals(selected, previousId) && !dependentChanged) {
			setter.accept(previousName);
			return;
		}
		var args = parameters(organization, department, position);
		args.put("id", selected);
		var names = jdbc.queryForList("SELECT item.name" + source(kind, department, position) + " AND item.id=:id", args, String.class);
		if (names.isEmpty()) throw new IllegalArgumentException("所选部门、职位或责任人无效，请核对当前机构及任职关系");
		setter.accept(names.getFirst());
	}

	private Map<String, Object> parameters(String organization, String departmentId, String positionId) {
		var params = new HashMap<String, Object>();
		params.put("organization", organization);
		params.put("department", departmentId);
		params.put("position", positionId);
		return params;
	}

	private String source(Kind kind, String department, String position) {
		return switch (kind) {
			case VENUE -> """
					 FROM (SELECT v.id,v.path AS name,v.code
					       FROM edu_asset_venue_option v
					       WHERE :organization IN (v.campus_id,v.school_id) AND v.enabled) item WHERE true
					""";
			case DEPARTMENT -> """
					 FROM (SELECT id, organization_unit_name AS name, organization_unit_code AS code
					       FROM t_organization_unit WHERE org_id=:organization AND status=1) item WHERE true
					""";
			case POSITION -> """
					 FROM (SELECT id, position_name AS name, position_code AS code
					       FROM t_position WHERE organization_id=:organization AND status=1) item WHERE true
					""";
			case EMPLOYEE, ACCOUNT -> """
					 FROM (SELECT e.id,e.employee_name AS name,e.employee_code AS code FROM t_iam_employee e
					       WHERE e.employment_status='ACTIVE' AND EXISTS (
					           SELECT 1 FROM t_employee_assignment a
					           JOIN t_organization_unit d ON d.id=a.organization_unit_id AND d.org_id=a.organization_id AND d.status=1
					           WHERE a.employee_id=e.id AND a.organization_id=:organization AND a.status=1
					             AND (a.effective_from IS NULL OR a.effective_from<=CURRENT_DATE)
					             AND (a.effective_to IS NULL OR a.effective_to>=CURRENT_DATE)
					""" + (department != null && !department.isBlank() ? " AND a.organization_unit_id=:department" : "")
					+ (position != null && !position.isBlank() ? " AND a.position_id=:position" : "") + ")) item WHERE true"
					+ (kind == Kind.ACCOUNT ? " AND EXISTS(SELECT 1 FROM t_admin_user u WHERE u.employee_id=item.id AND u.status=1 AND NOT coalesce(u.account_locked,false))" : "");
		};
	}

	private String normalized(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
