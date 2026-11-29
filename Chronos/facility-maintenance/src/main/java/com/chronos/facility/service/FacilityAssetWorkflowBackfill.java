package com.chronos.facility.service;

import com.chronos.workflow.WorkflowService;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class FacilityAssetWorkflowBackfill {
	private static final Logger LOG = LoggerFactory.getLogger(FacilityAssetWorkflowBackfill.class);
	private final JdbcTemplate jdbc;
	private final FacilityAssetLifecycleService lifecycle;
	private final WorkflowService workflows;
	private String afterId = "";

	public FacilityAssetWorkflowBackfill(JdbcTemplate jdbc, FacilityAssetLifecycleService lifecycle, WorkflowService workflows) {
		this.jdbc = jdbc;
		this.lifecycle = lifecycle;
		this.workflows = workflows;
	}

	@Scheduled(initialDelay = 30000, fixedDelay = 60000)
	public void recover() {
		closeRetiredDesignTasks();
		var ids = jdbc.queryForList("""
				SELECT id FROM fm_asset_lifecycle_request
				WHERE workflow_instance_id IS NULL AND operation IN ('ACQUIRE','TRANSFER','RETIRE') AND status IN ('PENDING_REVIEW','FIRST_REVIEW','SECOND_REVIEW')
				    AND id>? ORDER BY id LIMIT 50
				""", String.class, afterId);
		for (String id : ids) {
			try {
				lifecycle.migratePending(id);
			} catch (RuntimeException error) {
				LOG.warn("历史资产待审单暂未接入流程，requestId={}，原因={}", id, error.getMessage());
			}
		}
		afterId = ids.size() == 50 ? ids.getLast() : "";
	}
	private void closeRetiredDesignTasks() {
		var rows = jdbc.queryForList("""
				SELECT r.id,r.workflow_instance_id
				FROM fm_asset_lifecycle_request r JOIN wf_instance i ON i.id=r.workflow_instance_id
				WHERE r.operation='DESIGN' AND i.status='RUNNING'
				ORDER BY r.requested_at,r.id LIMIT 50
				""");
		for (var row : rows) {
			try {
				workflows.terminateDiscontinuedBusiness(row.get("workflow_instance_id").toString(), row.get("id").toString(),
						Set.of(FacilityAssetWorkflowAccess.PREFIX + "DESIGN", FacilityAssetWorkflowAccess.PREFIX + "FINAL"),
						"资产设计需求审批已取消");
			} catch (RuntimeException error) {
				LOG.warn("历史资产设计需求待办终止失败，requestId={}，原因={}", row.get("id"), error.getMessage());
			}
		}
	}

}
