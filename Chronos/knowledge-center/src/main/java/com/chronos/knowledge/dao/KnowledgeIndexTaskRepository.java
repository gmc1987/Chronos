package com.chronos.knowledge.dao;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.chronos.knowledge.model.KnowledgeIndexTask;

import jakarta.persistence.LockModeType;

public interface KnowledgeIndexTaskRepository extends JpaRepository<KnowledgeIndexTask, String> {
	Page<KnowledgeIndexTask> findByKnowledgeBaseIdOrderByCreateTimeDesc(String knowledgeBaseId, Pageable pageable);

	// Rebuilt documents receive new chunk IDs. Keep the previous UPSERTs in history,
	// but exclude work for removed chunks from the live index state.
	@Query("""
			select count(task) from KnowledgeIndexTask task
			where task.knowledgeBaseId = :knowledgeBaseId and task.status in :statuses
			  and (task.operation = 'DELETE' or exists (select 1 from KnowledgeChunk chunk where chunk.id = task.chunkId))
			""")
	long countByKnowledgeBaseIdAndStatusIn(@Param("knowledgeBaseId") String knowledgeBaseId, @Param("statuses") List<String> statuses);

	@Query("""
			select count(task) from KnowledgeIndexTask task
			where task.documentId = :documentId and task.status in :statuses
			  and (task.operation = 'DELETE' or exists (select 1 from KnowledgeChunk chunk where chunk.id = task.chunkId))
			""")
	long countByDocumentIdAndStatusIn(@Param("documentId") String documentId, @Param("statuses") List<String> statuses);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select task from KnowledgeIndexTask task where task.id = :id")
	java.util.Optional<KnowledgeIndexTask> findLockedById(@Param("id") String id);

	@Query("""
			select task.id from KnowledgeIndexTask task
			where task.status in ('PENDING', 'RETRY')
			  and (task.nextAttemptAt is null or task.nextAttemptAt <= :now)
			  and (task.operation = 'DELETE' or exists (select 1 from KnowledgeChunk chunk where chunk.id = task.chunkId))
			order by task.createTime
			""")
	List<String> findDueIds(@Param("now") LocalDateTime now, Pageable pageable);
}
