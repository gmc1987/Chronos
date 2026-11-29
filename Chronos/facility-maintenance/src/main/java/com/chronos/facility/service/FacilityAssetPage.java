package com.chronos.facility.service;

import com.chronos.commons.model.PageView;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

final class FacilityAssetPage {
	private FacilityAssetPage() { }

	static PageView<Map<String, Object>> empty(int page, int size) {
		int number = Math.max(0, page);
		return new PageView<>(List.of(), 0, 0, number, Math.clamp(size, 1, 100), number == 0, true);
	}

	static PageView<Map<String, Object>> query(NamedParameterJdbcTemplate jdbc, String select, String from, String order,
			MapSqlParameterSource args, String keyword, String status, int page, int size) {
		int number = Math.max(0, page);
		int limit = Math.clamp(size, 1, 100);
		args.addValue("keyword", Objects.toString(keyword, "").strip()).addValue("status", Objects.toString(status, ""));
		long total = jdbc.queryForObject("SELECT count(*) " + from, args, Long.class);
		int pages = (int) Math.min(Integer.MAX_VALUE, (total+limit-1)/limit);
		args.addValue("limit", limit).addValue("offset", (long) number*limit);
		var rows = jdbc.queryForList(select + " " + from + " ORDER BY " + order + " LIMIT :limit OFFSET :offset", args);
		return new PageView<>(rows, total, pages, number, limit, number==0, number>=pages-1);
	}
}
