package com.chronos.workflow.event;

import java.util.Map;

/** Synchronous, inside the approval transaction and before the engine advances. */
public record WorkflowTaskApprovalEvent(String instanceId, String flowCode, String nodeKey, String actor,
		String comment, Map<String, Object> runtimeVariables) {
}
