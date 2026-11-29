package com.chronos.workflow.event;

/** Workflow withdrawal or administrative termination, in the closing transaction. */
public record WorkflowClosedEvent(String instanceId, String flowCode, String status) {
}
