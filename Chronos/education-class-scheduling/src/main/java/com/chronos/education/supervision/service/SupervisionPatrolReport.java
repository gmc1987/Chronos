package com.chronos.education.supervision.service;

import com.chronos.education.scheduling.service.EducationDataScopeService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SupervisionPatrolReport {
	private static final String TOTALS = """
			WITH lessons AS (
			    SELECT a.id, a.status, a.patrol_department_id, a.patrol_department_name, a.observed_course,
			           a.observed_starts_at, a.supervisor_id
			    FROM edu_supervision_assignment a
			    WHERE a.school_id = :school AND a.patrol_term_code = :term AND a.campus_id IN (:campuses)
			      AND (:keyword = '' OR strpos(lower(coalesce(a.patrol_department_name, '未归属部门')), lower(:keyword)) > 0)
			), metrics AS (
			    SELECT l.*, r.id AS record_id,
			           count(i.id) AS issues, count(i.id) FILTER (WHERE i.status = 'CLOSED') AS closed
			    FROM lessons l LEFT JOIN edu_supervision_record r ON r.assignment_id = l.id
			    LEFT JOIN edu_supervision_issue i ON i.record_id = r.id
			    GROUP BY l.id, l.status, l.patrol_department_id, l.patrol_department_name,
			             l.observed_course, l.observed_starts_at, l.supervisor_id, r.id
			)
			""";
	private static final String SUMMARY = """
			SELECT coalesce(max(patrol_department_name), '未归属部门') AS department,
			       count(*) AS assigned, count(*) FILTER (WHERE status = 'COMPLETED') AS completed,
			       count(record_id) AS evaluated, sum(issues) AS issues, sum(closed) AS closed
			FROM metrics GROUP BY patrol_department_id
			""";

	private final EducationDataScopeService scopes;
	private final SupervisionPatrolSchedule schedule;
	private final NamedParameterJdbcTemplate jdbc;

	public record Summary(String department, long assigned, long completed, long evaluated, long issues, long closed) {}

	public Page<Summary> page(String actor, String school, String term, String keyword, PageRequest paging) {
		var params = parameters(actor, school, term, keyword);
		if (params.isEmpty()) return Page.empty(paging);
		var all = new java.util.HashMap<>(params);
		all.put("offset", paging.getOffset());
		all.put("size", paging.getPageSize());
		var rows = jdbc.query(TOTALS + SUMMARY + " ORDER BY department, patrol_department_id LIMIT :size OFFSET :offset",
				all, this::summary);
		Long total = jdbc.queryForObject(TOTALS + "SELECT count(*) FROM (" + SUMMARY + ") groups", params, Long.class);
		return new PageImpl<>(rows, paging, total == null ? 0 : total);
	}

	public byte[] workbook(String actor, String school, String term, String keyword) throws IOException {
		var params = parameters(actor, school, term, keyword);
		try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
			var summary = workbook.createSheet("部门汇总");
			summary.setDefaultColumnWidth(17);
			summary.setColumnWidth(0, 26 * 256);
			writeRow(summary, 0, "学期", term);
			writeRow(summary, 2, "授课教师归属部门", "已分派", "已完成", "已评价", "问题数", "已关闭");
			var details = workbook.createSheet("巡堂课次明细");
			details.setDefaultColumnWidth(20);
			writeRow(details, 0, "巡堂任务编号", "归属部门", "课程", "日期时间", "督导账号", "任务状态", "问题数", "已关闭");
			if (!params.isEmpty()) {
				var data = jdbc.query(TOTALS + SUMMARY + " ORDER BY department, patrol_department_id", params, this::summary);
				for (var row : data) {
					writeRow(summary, summary.getLastRowNum() + 1, row.department(), row.assigned(), row.completed(),
							row.evaluated(), row.issues(), row.closed());
				}
				jdbc.query(TOTALS + """
						SELECT id, coalesce(patrol_department_name, '未归属部门') AS department, observed_course,
						       observed_starts_at, supervisor_id, status, issues, closed
						FROM metrics ORDER BY observed_starts_at, id
						""", params, rs -> {
					writeRow(details, details.getLastRowNum() + 1, rs.getString("id"), rs.getString("department"),
							rs.getString("observed_course"), rs.getTimestamp("observed_starts_at").toLocalDateTime()
									.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
							rs.getString("supervisor_id"), status(rs.getString("status")),
							rs.getLong("issues"), rs.getLong("closed"));
				});
			}
			summary.createFreezePane(0, 3);
			details.createFreezePane(0, 1);
			workbook.write(output);
			return output.toByteArray();
		}
	}

	private Map<String, Object> parameters(String actor, String school, String term, String keyword) {
		var scope = scopes.resolve(actor);
		schedule.requireTerm(school, term);
		var campuses = scopes.scheduleOrganizationCampuses(scope, school);
		if (campuses.isEmpty()) return Map.of();
		return Map.of("school", school, "term", term, "campuses", campuses, "keyword", keyword.strip());
	}

	private Summary summary(ResultSet rs, int index) throws SQLException {
		return new Summary(rs.getString("department"), rs.getLong("assigned"), rs.getLong("completed"),
				rs.getLong("evaluated"), rs.getLong("issues"), rs.getLong("closed"));
	}

	private void writeRow(org.apache.poi.ss.usermodel.Sheet sheet, int index, Object... values) {
		var row = sheet.createRow(index);
		for (int column = 0; column < values.length; column++) {
			var cell = row.createCell(column);
			if (values[column] instanceof Number number) cell.setCellValue(number.doubleValue());
			else if (values[column] != null) cell.setCellValue(values[column].toString());
		}
	}

	private String status(String code) {
		return switch (code) {
			case "PENDING" -> "待接受";
			case "ACCEPTED" -> "已接受";
			case "CHECKED_IN" -> "已签到";
			case "COMPLETED" -> "已完成";
			default -> code;
		};
	}
}
