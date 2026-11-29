package com.chronos.facility.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class FacilityAssetOperationGuard {
	private final JdbcTemplate jdbc;

	public FacilityAssetOperationGuard(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public void requireAvailable(String assetId, boolean allLifecycleRequests) {
		boolean busy = Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS(SELECT 1 FROM fm_asset_maintenance_order WHERE asset_id=?
				        AND status NOT IN ('COMPLETED','CANCELLED'))
				    OR EXISTS(SELECT 1 FROM fm_asset_lifecycle_request WHERE asset_id=?
				        AND (operation='ISSUE' OR (? AND operation IN ('TRANSFER','RETIRE')))
				        AND status IN ('PENDING_REVIEW','FIRST_REVIEW','SECOND_REVIEW','AWAITING_HANDOVER','AWAITING_RECEIPT'))
				""", Boolean.class, assetId, assetId, allLifecycleRequests));
		if (busy) throw new IllegalStateException("此资产已有待完成的出库、维保或变更申请，请先处理原单据");
	}
}
