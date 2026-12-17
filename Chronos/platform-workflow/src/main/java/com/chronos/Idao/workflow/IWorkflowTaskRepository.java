package com.chronos.Idao.workflow;

import com.chronos.model.workflow.WorkflowTask;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IWorkflowTaskRepository extends JpaRepository<WorkflowTask, String> {
	List<WorkflowTask> findByAssigneeAndStatusOrderByCreateTimeDesc(String assignee, String status);
	List<WorkflowTask> findByAssigneeOrderByCreateTimeDesc(String assignee);

	List<WorkflowTask> findByInstanceIdOrderByCreateTimeAsc(String instanceId);

	@Query("""
			select case when count(t) > 0 then true else false end
			from WorkflowTask t
			where t.instanceId = :instanceId and t.status = 'CLAIMABLE' and t.assignee is null
			  and exists (select c.id from WorkflowTaskCandidate c where c.taskId = t.id
			              and c.subjectType = 'USER' and c.subjectId = :username)
			""")
	boolean existsClaimableTaskForUser(@Param("instanceId") String instanceId, @Param("username") String username);

	Optional<WorkflowTask> findByEngineTaskId(String engineTaskId);
	List<WorkflowTask> findByStatusAndDueAtBefore(String status,java.time.LocalDateTime dueAt);
	List<WorkflowTask> findByStatusInAndDueAtIsNotNull(Collection<String> statuses);

	long countByStatusInAndCreateTimeBefore(Collection<String> statuses, java.time.LocalDateTime threshold);

	long countByStatusInAndDueAtBefore(Collection<String> statuses, java.time.LocalDateTime threshold);
}
