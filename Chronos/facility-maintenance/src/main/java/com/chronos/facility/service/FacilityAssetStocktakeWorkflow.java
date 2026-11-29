package com.chronos.facility.service;

import static com.chronos.facility.service.FacilityAssetStocktakeService.FLOW;
import static com.chronos.facility.service.FacilityAssetStocktakeService.required;
import static com.chronos.facility.service.FacilityAssetStocktakeService.string;

import com.chronos.workflow.WorkflowTaskAccessGuard;
import com.chronos.workflow.event.WorkflowClosedEvent;
import com.chronos.workflow.event.WorkflowCompletedEvent;
import com.chronos.workflow.event.WorkflowRejectedEvent;
import com.chronos.workflow.event.WorkflowStartedEvent;
import com.chronos.workflow.event.WorkflowTaskApprovalEvent;
import java.util.List;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
public class FacilityAssetStocktakeWorkflow implements WorkflowTaskAccessGuard {
	private final FacilityAssetStocktakeService service;
	private final FacilityAssetWorkflowAccess reviewers;
	private final JdbcTemplate jdbc;

	public FacilityAssetStocktakeWorkflow(FacilityAssetStocktakeService service, FacilityAssetWorkflowAccess reviewers, JdbcTemplate jdbc) {
		this.service = service;
		this.reviewers = reviewers;
		this.jdbc = jdbc;
	}

	@Scheduled(fixedDelayString = "${chronos.facility.stocktake.publish-interval-ms:30000}")
	public void publishDue() {
		service.publishDue();
	}

	@Override
	public boolean supports(String flowCode) {
		return FLOW.equals(flowCode);
	}

	@Override
	public boolean canAccess(String businessKey, String actor) {
		try {
			return service.visible(service.review(businessKey, false), actor);
		} catch (IllegalArgumentException missing) {
			return false;
		}
	}

	@Override
	public boolean canView(String businessKey, String actor) {
		return canAccess(businessKey, actor);
	}

	@Override
	public void requireAccess(String businessKey, String actor) {
		if (!canAccess(businessKey, actor)) throw new AccessDeniedException("无权访问该盘点复核");
	}

	@EventListener
	public void started(WorkflowStartedEvent event) {
		if (!supports(event.flowCode())) return;
		String id = jdbc.queryForObject("SELECT business_key FROM wf_instance WHERE id=?", String.class, event.instanceId());
		var review = service.review(id, true);
		if (!event.actor().equals(review.get("submitted_by")) || !"PENDING".equals(review.get("status"))
				|| !"REVIEW".equals(review.get("group_status")) || review.get("workflow_instance_id") != null) {
			throw new AccessDeniedException("请先从盘点子任务提交复核");
		}
		var candidates = reviewers.candidates(review, List.of(event.actor()));
		if (candidates.isEmpty()) throw new IllegalStateException("当前机构没有可复核盘点结果的独立资产审核员");
		event.runtimeVariables().put("assetReviewers", candidates);
		service.started(event.instanceId(), event.actor(), candidates, review);
	}

	@EventListener
	public void approving(WorkflowTaskApprovalEvent event) {
		if (!supports(event.flowCode())) return;
		var review = requireReviewer(event.instanceId(), event.actor());
		jdbc.update("UPDATE fm_asset_stocktake_review SET opinion=? WHERE id=?",
				required(event.comment(), 2000, "复核意见"), review.get("id"));
	}

	@EventListener
	public void completed(WorkflowCompletedEvent event) {
		if (!supports(event.flowCode())) return;
		var review = requireReviewer(event.instanceId(), event.completedBy());
		service.decide(event.instanceId(), "APPROVED", event.completedBy(), string(review,"opinion"));
	}

	@EventListener
	public void rejected(WorkflowRejectedEvent event) {
		if (!supports(event.flowCode())) return;
		requireReviewer(event.instanceId(), event.rejectedBy());
		service.decide(event.instanceId(), "REJECTED", event.rejectedBy(), required(event.comment(), 2000, "退回原因"));
	}

	@EventListener
	public void closed(WorkflowClosedEvent event) {
		if (supports(event.flowCode())) service.decide(event.instanceId(), "CLOSED", null, event.status());
	}

	private Map<String, Object> requireReviewer(String instance, String actor) {
		String key = jdbc.queryForObject("SELECT business_key FROM wf_instance WHERE id=?", String.class, instance);
		var review = service.review(key, true);
		if (!reviewers.canReview(review, actor)) throw new AccessDeniedException("请由本机构的独立资产审核员复核");
		return review;
	}
}
