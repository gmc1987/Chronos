package com.chronos.knowledge.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Page;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.chronos.knowledge.dao.KnowledgeBaseRepository;
import com.chronos.knowledge.dao.KnowledgeChunkRepository;
import com.chronos.knowledge.dao.KnowledgeDocumentRepository;
import com.chronos.knowledge.model.KnowledgeBase;
import com.chronos.knowledge.model.KnowledgeChunk;
import com.chronos.knowledge.model.KnowledgeDocument;
import com.chronos.ai.service.AiModelChatService;
import com.chronos.ai.service.EmbeddingService;
import com.chronos.service.factory.LLMServiceStrategy;
import com.chronos.service.iService.IAuditLogService;

/** 知识库最小生产闭环：管理、导入、稳定分段、检索和可追溯引用。 */
@Service
public class KnowledgeService {
	private static final int MAX_DOCUMENT_BYTES = 10 * 1024 * 1024;
	private static final int MAX_CHUNK_LENGTH = 1000;
	private static final int DEFAULT_SEARCH_LIMIT = 20;
	private static final int MAX_SEARCH_LIMIT = 100;

	private final KnowledgeBaseRepository knowledgeBases;
	private final KnowledgeDocumentRepository documents;
	private final KnowledgeChunkRepository chunks;
	private final KnowledgeDocumentTextExtractor textExtractor;
	private final AiModelChatService aiModelChatService;
	private final IAuditLogService auditLogService;
	private final EmbeddingService embeddingService;
	private final MilvusVectorStore vectorStore;
	private final KnowledgeIndexCoordinator indexCoordinator;

	@Autowired
	public KnowledgeService(
			KnowledgeBaseRepository knowledgeBases,
			KnowledgeDocumentRepository documents,
			KnowledgeChunkRepository chunks,
			KnowledgeDocumentTextExtractor textExtractor,
			AiModelChatService aiModelChatService,
			IAuditLogService auditLogService,
			EmbeddingService embeddingService,
			MilvusVectorStore vectorStore,
			KnowledgeIndexCoordinator indexCoordinator) {
		this.knowledgeBases = knowledgeBases;
		this.documents = documents;
		this.chunks = chunks;
		this.textExtractor = textExtractor;
		this.aiModelChatService = aiModelChatService;
		this.auditLogService = auditLogService;
		this.embeddingService = embeddingService;
		this.vectorStore = vectorStore;
		this.indexCoordinator = indexCoordinator;
	}

	public KnowledgeService(KnowledgeBaseRepository knowledgeBases, KnowledgeDocumentRepository documents,
			KnowledgeChunkRepository chunks, KnowledgeDocumentTextExtractor textExtractor,
			AiModelChatService aiModelChatService, IAuditLogService auditLogService) {
		this(knowledgeBases, documents, chunks, textExtractor, aiModelChatService, auditLogService, null, null, null);
	}

	/**
	 * Kept for module-level tests and callers that only need the document
	 * pipeline. Production wiring uses the public ai-gateway service above.
	 */
	public KnowledgeService(
			KnowledgeBaseRepository knowledgeBases,
			KnowledgeDocumentRepository documents,
			KnowledgeChunkRepository chunks,
			KnowledgeDocumentTextExtractor textExtractor,
			@Qualifier("deepseekService") LLMServiceStrategy llmService,
			IAuditLogService auditLogService) {
		this(
				knowledgeBases,
				documents,
				chunks,
				textExtractor,
				(modelId, message) -> llmService.chat(message),
				auditLogService, null, null, null);
	}

	public List<KnowledgeBase> knowledgeBases() {
		return knowledgeBases.findAllByOrderByCreateTimeDesc();
	}
	public List<KnowledgeBase> knowledgeBases(java.util.Collection<String> organizationIds) {
		return organizationIds == null ? knowledgeBases() : knowledgeBases.findByOrganizationIdInOrderByCreateTimeDesc(organizationIds);
	}

	public Page<KnowledgeBase> knowledgeBases(int page, int size) {
		return knowledgeBases.findAllByOrderByCreateTimeDesc(PageRequest.of(
				Math.max(0, page), Math.min(Math.max(1, size), 100)));
	}
	public Page<KnowledgeBase> knowledgeBases(java.util.Collection<String> organizationIds, int page, int size) {
		if (organizationIds == null) return knowledgeBases(page, size);
		return knowledgeBases.findByOrganizationIdInOrderByCreateTimeDesc(organizationIds, PageRequest.of(
				Math.max(0, page), Math.min(Math.max(1, size), 100)));
	}
	public String knowledgeBaseOrganization(String id) {
		return knowledgeBases.findById(id).orElseThrow(() -> new IllegalArgumentException("知识库不存在")).getOrganizationId();
	}
	public String documentOrganization(String id) {
		KnowledgeDocument document = documents.findById(id).orElseThrow(() -> new IllegalArgumentException("知识文档不存在"));
		return knowledgeBaseOrganization(document.getKnowledgeBaseId());
	}

	@Transactional
	public KnowledgeBase saveKnowledgeBase(String id, KnowledgeBase command) {
		requireText(command.getBaseCode(), "知识库编码不能为空");
		requireText(command.getBaseName(), "知识库名称不能为空");
		KnowledgeBase value = id == null
				? new KnowledgeBase()
				: knowledgeBases.findById(id)
						.orElseThrow(() -> new IllegalArgumentException("知识库不存在"));
		if (id == null && knowledgeBases.existsByBaseCode(command.getBaseCode().trim())) {
			throw new IllegalArgumentException("知识库编码已存在");
		}
		boolean wasVector = "VECTOR".equals(value.getRetrievalMode());
		value.setBaseCode(command.getBaseCode().trim());
		value.setBaseName(command.getBaseName().trim());
		value.setDescription(trimToNull(command.getDescription()));
		String organizationId = trimToNull(command.getOrganizationId());
		if (id == null && organizationId == null) throw new IllegalArgumentException("知识库所属机构不能为空");
		if (id == null) value.setOrganizationId(organizationId);
		value.setEnabled(command.getEnabled() == null || command.getEnabled());
		value.setAnswerModelId(trimToNull(command.getAnswerModelId()));
		value.setRetrievalMode(command.getRetrievalMode() == null ? "KEYWORD" : command.getRetrievalMode().trim().toUpperCase());
		if (!"KEYWORD".equals(value.getRetrievalMode()) && !"VECTOR".equals(value.getRetrievalMode())) {
			throw new IllegalArgumentException("检索模式只能是 KEYWORD 或 VECTOR");
		}
		String embeddingModelId = trimToNull(command.getEmbeddingModelId());
		if ("VECTOR".equals(value.getRetrievalMode())) {
			// Validate the configured model without sending any text to the provider.
			embeddingService.requireEnabledModel(embeddingModelId);
		}
		value.setEmbeddingModelId(embeddingModelId);
		value.setAllowKeywordFallback(command.getAllowKeywordFallback() == null || command.getAllowKeywordFallback());
		KnowledgeBase saved = knowledgeBases.save(value);
		if (id != null && !wasVector && "VECTOR".equals(saved.getRetrievalMode())) {
			for (KnowledgeDocument document : documents.findByKnowledgeBaseIdOrderByCreateTimeDesc(id)) {
				for (KnowledgeChunk chunk : chunks.findByDocumentIdOrderByChunkIndexAsc(document.getId())) {
					indexCoordinator.enqueueUpsert(id, document.getId(), chunk);
				}
			}
		}
		return saved;
	}

	@Transactional
	public void deleteKnowledgeBase(String id) {
		if (documents.countByKnowledgeBaseId(id) > 0) {
			throw new IllegalArgumentException("知识库下存在文档，不能删除");
		}
		knowledgeBases.deleteById(id);
	}

	public List<KnowledgeDocument> documents(String knowledgeBaseId) {
		knowledgeBases.findById(knowledgeBaseId)
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在"));
		return documents.findByKnowledgeBaseIdOrderByCreateTimeDesc(knowledgeBaseId);
	}

	public Page<KnowledgeDocument> documents(String knowledgeBaseId, int page, int size) {
		knowledgeBases.findById(knowledgeBaseId)
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在"));
		return documents.findByKnowledgeBaseIdOrderByCreateTimeDesc(
				knowledgeBaseId,
				PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100)));
	}

	@Transactional
	public KnowledgeDocument createTextDocument(DocumentCommand command) {
		requireText(command.knowledgeBaseId(), "知识库不能为空");
		requireText(command.title(), "文档标题不能为空");
		requireText(command.content(), "文档内容不能为空");
		return persistDocument(
				command.knowledgeBaseId(),
				command.title(),
				"TEXT",
				null,
				command.content());
	}

	@Transactional
	public KnowledgeDocument importDocument(
			String knowledgeBaseId,
			String title,
			MultipartFile file) throws IOException {
		if (file == null || file.isEmpty()) {
			throw new IllegalArgumentException("请选择要导入的文件");
		}
		if (file.getSize() > MAX_DOCUMENT_BYTES) {
			throw new IllegalArgumentException("文档不能超过 10MB");
		}
		String filename = file.getOriginalFilename();
		String content = textExtractor.extract(file, filename);
		String resolvedTitle = trimToNull(title);
		if (resolvedTitle == null) {
			resolvedTitle = filename;
		}
		return persistDocument(
				knowledgeBaseId,
				resolvedTitle,
				"UPLOAD",
				filename,
				content);
	}

	@Transactional
	public void deleteDocument(String id) {
		KnowledgeDocument document = documents.findLockedById(id)
				.orElseThrow(() -> new IllegalArgumentException("知识文档不存在"));
		List<KnowledgeChunk> oldChunks = chunks.findByDocumentIdOrderByChunkIndexAsc(id);
		if (indexCoordinator != null) {
			indexCoordinator.enqueueDeletes(document.getKnowledgeBaseId(), id, oldChunks);
		}
		chunks.deleteByDocumentId(id);
		documents.deleteById(id);
	}

	/**
	 * 从已保存的原始文本重新生成全部分段。
	 *
	 * <p>文档行锁避免两个管理员并发重建；删除旧分段和写入新分段位于同一事务，
	 * 任一新分段失败都会回滚并保留旧索引。</p>
	 */
	@Transactional
	public KnowledgeDocument rebuildDocument(String id, String actor) {
		KnowledgeDocument document = documents.findLockedById(id)
				.orElseThrow(() -> new IllegalArgumentException("知识文档不存在"));
		knowledgeBases.findById(document.getKnowledgeBaseId())
				.filter(item -> Boolean.TRUE.equals(item.getEnabled()))
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在或已停用"));
		requireText(document.getContent(), "知识文档没有可重建的文本内容");
		List<String> segments = split(document.getContent());

		List<KnowledgeChunk> oldChunks = chunks.findByDocumentIdOrderByChunkIndexAsc(id);
		if (indexCoordinator != null) {
			indexCoordinator.enqueueDeletes(document.getKnowledgeBaseId(), id, oldChunks);
		}
		chunks.deleteByDocumentId(id);
		chunks.flush();
		for (int index = 0; index < segments.size(); index++) {
			KnowledgeChunk chunk = new KnowledgeChunk();
			chunk.setDocumentId(id);
			chunk.setChunkIndex(index + 1);
			chunk.setContent(segments.get(index));
			chunk = chunks.save(chunk);
			if (indexCoordinator != null) {
				indexCoordinator.enqueueUpsert(document.getKnowledgeBaseId(), id, chunk);
			}
		}
		document.setChunkCount(segments.size());
		document.setStatus(indexCoordinator != null
				&& indexCoordinator.vectorEnabled(document.getKnowledgeBaseId()) ? "INDEXING" : "READY");
		document = documents.save(document);
		auditLogService.log(
				actor,
				"EDUCATION_KNOWLEDGE_DOCUMENT_REBUILD",
				"documentId=" + id + ", chunkCount=" + segments.size());
		return document;
	}

	@Transactional
	public KnowledgeBase rebuildBaseIndex(String id, String actor) {
		KnowledgeBase base = knowledgeBases.findById(id)
				.filter(item -> Boolean.TRUE.equals(item.getEnabled()))
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在或已停用"));
		for (KnowledgeDocument document : documents.findByKnowledgeBaseIdOrderByCreateTimeDesc(id)) {
			rebuildDocument(document.getId(), actor);
		}
		return knowledgeBases.findById(base.getId()).orElse(base);
	}

	@Transactional(readOnly = true)
	public List<SearchResult> search(String knowledgeBaseId, String keyword, Integer limit) {
		requireText(keyword, "检索关键词不能为空");
		KnowledgeBase base = knowledgeBases.findById(knowledgeBaseId)
				.filter(item -> Boolean.TRUE.equals(item.getEnabled()))
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在或已停用"));
		int safeLimit = limit == null
				? DEFAULT_SEARCH_LIMIT
				: Math.max(1, Math.min(limit, MAX_SEARCH_LIMIT));
		List<KnowledgeChunk> matches = retrieveChunks(base, keyword, safeLimit);
		Map<String, KnowledgeDocument> documentMap = new HashMap<>();
		for (KnowledgeDocument document : documents.findByKnowledgeBaseIdOrderByCreateTimeDesc(knowledgeBaseId)) {
			documentMap.put(document.getId(), document);
		}
		return matches.stream().map(chunk -> {
			KnowledgeDocument document = documentMap.get(chunk.getDocumentId());
			return new SearchResult(
					chunk.getDocumentId(),
					document == null ? "未知文档" : document.getTitle(),
					document == null ? null : document.getOriginalFilename(),
					chunk.getChunkIndex(),
					chunk.getContent());
		}).toList();
	}

	/**
	 * 教育助手只允许依据命中的校内知识回答，并把引用作为结构化字段返回。
	 * 模型无法调用时直接报错，禁止用模板文本伪装成模型结论。
	 */
	public AssistantAnswer ask(
			String knowledgeBaseId,
			String question,
			Authentication authentication) {
		requireText(question, "问题不能为空");
		List<SearchResult> references = relevantReferences(knowledgeBaseId, question, 5);
		if (references.isEmpty()) {
			return new AssistantAnswer(
					"当前知识库没有找到足够依据，请联系知识库管理员补充资料。",
					List.of(),
					false);
		}
		StringBuilder prompt = new StringBuilder();
		prompt.append("你是学校教务助手。只能依据下列资料回答，不得编造制度或数据。")
				.append("回答应简洁，并在相关结论后标注[资料1]格式的来源编号。\n\n")
				.append("用户问题：").append(question.trim()).append("\n\n");
		for (int index = 0; index < references.size(); index++) {
			SearchResult reference = references.get(index);
			prompt.append("[资料").append(index + 1).append("] ")
					.append(reference.documentTitle())
					.append(" 第").append(reference.chunkIndex()).append("段\n")
					.append(reference.content()).append("\n\n");
		}
		KnowledgeBase knowledgeBase = knowledgeBases.findById(knowledgeBaseId)
				.filter(item -> Boolean.TRUE.equals(item.getEnabled()))
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在或已停用"));
		String answer = aiModelChatService.chat(
				knowledgeBase.getAnswerModelId(),
				prompt.toString());
		String username = authentication == null ? "UNKNOWN" : authentication.getName();
		auditLogService.log(
				username,
				"EDUCATION_AI_ASSISTANT_ASK",
				"knowledgeBaseId=" + knowledgeBaseId + ", referenceCount=" + references.size());
		return new AssistantAnswer(answer, references, true);
	}

	private List<SearchResult> relevantReferences(
			String knowledgeBaseId,
			String question,
			int limit) {
		knowledgeBases.findById(knowledgeBaseId)
				.filter(item -> Boolean.TRUE.equals(item.getEnabled()))
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在或已停用"));
		KnowledgeBase base = knowledgeBases.findById(knowledgeBaseId).orElseThrow();
		List<KnowledgeChunk> matches = retrieveChunks(base, question, limit);
		Map<String, KnowledgeDocument> documentMap = new HashMap<>();
		for (KnowledgeDocument document : documents.findByKnowledgeBaseIdOrderByCreateTimeDesc(knowledgeBaseId)) {
			documentMap.put(document.getId(), document);
		}
		return matches.stream().map(chunk -> {
			KnowledgeDocument document = documentMap.get(chunk.getDocumentId());
			return new SearchResult(
					chunk.getDocumentId(),
					document == null ? "未知文档" : document.getTitle(),
					document == null ? null : document.getOriginalFilename(),
					chunk.getChunkIndex(),
					chunk.getContent());
		}).toList();
	}

	private List<KnowledgeChunk> retrieveChunks(KnowledgeBase base, String query, int limit) {
		if (!"VECTOR".equalsIgnoreCase(base.getRetrievalMode())) {
		return keywordChunks(base.getId(), query, limit);
		}
		try {
		if (embeddingService == null || vectorStore == null || !vectorStore.available()) {
			throw new IllegalStateException("Milvus/Embedding 未配置");
		}
		List<String> ids = vectorStore.search(
				base.getId(),
				embeddingService.embed(query, base.getEmbeddingModelId()),
				limit);
		if (!ids.isEmpty()) {
			Map<String, KnowledgeChunk> byId = new HashMap<>();
			chunks.findAllById(ids).forEach(chunk -> byId.put(chunk.getId(), chunk));
			var documentIds = documents.findByKnowledgeBaseIdOrderByCreateTimeDesc(base.getId()).stream()
					.map(KnowledgeDocument::getId).collect(java.util.stream.Collectors.toSet());
			var scoped = ids.stream().map(byId::get).filter(java.util.Objects::nonNull)
					.filter(chunk -> documentIds.contains(chunk.getDocumentId())).toList();
			if (!scoped.isEmpty()) return scoped;
		}
		throw new IllegalStateException("向量检索未命中结果");
		} catch (RuntimeException ex) {
		if (!Boolean.TRUE.equals(base.getAllowKeywordFallback())) {
			throw ex;
		}
		return keywordChunks(base.getId(), query, limit);
		}
	}

	private List<KnowledgeChunk> keywordChunks(String knowledgeBaseId, String query, int limit) {
		Set<String> terms = retrievalTerms(query);
		Map<String, KnowledgeChunk> matches = new LinkedHashMap<>();
		for (String term : terms) {
		for (KnowledgeChunk chunk : chunks.search(
				knowledgeBaseId,
				term,
				PageRequest.of(0, limit))) {
			matches.putIfAbsent(chunk.getId(), chunk);
			if (matches.size() >= limit) {
				return new ArrayList<>(matches.values());
			}
		}
		}
		return new ArrayList<>(matches.values());
	}

	/** 中文问句没有天然空格，使用原问句、分词和连续双字词逐级召回。 */
	private Set<String> retrievalTerms(String question) {
		String normalized = question.trim().replaceAll("[\\p{P}\\p{S}\\s]+", " ");
		Set<String> terms = new LinkedHashSet<>();
		terms.add(normalized);
		for (String word : normalized.split(" ")) {
			if (word.length() >= 2) {
				terms.add(word);
			}
			for (int index = 0; index + 2 <= word.length(); index++) {
				terms.add(word.substring(index, index + 2));
			}
		}
		return terms;
	}

	private KnowledgeDocument persistDocument(
			String knowledgeBaseId,
			String title,
			String sourceType,
			String originalFilename,
			String content) {
		knowledgeBases.findById(knowledgeBaseId)
				.filter(item -> Boolean.TRUE.equals(item.getEnabled()))
				.orElseThrow(() -> new IllegalArgumentException("知识库不存在或已停用"));
		requireText(title, "文档标题不能为空");
		requireText(content, "文档没有可入库的文本内容");
		List<String> segments = split(content);
		KnowledgeDocument document = new KnowledgeDocument();
		document.setKnowledgeBaseId(knowledgeBaseId);
		document.setTitle(title.trim());
		document.setSourceType(sourceType);
		document.setOriginalFilename(trimToNull(originalFilename));
		document.setContent(content.trim());
		document.setChunkCount(segments.size());
		document.setStatus(indexCoordinator != null
				&& indexCoordinator.vectorEnabled(knowledgeBaseId) ? "INDEXING" : "READY");
		document = documents.save(document);
		for (int index = 0; index < segments.size(); index++) {
			KnowledgeChunk chunk = new KnowledgeChunk();
			chunk.setDocumentId(document.getId());
			chunk.setChunkIndex(index + 1);
			chunk.setContent(segments.get(index));
			chunk = chunks.save(chunk);
			if (indexCoordinator != null) {
				indexCoordinator.enqueueUpsert(knowledgeBaseId, document.getId(), chunk);
			}
		}
		return document;
	}

	private List<String> split(String source) {
		String normalized = source.replace("\r\n", "\n").replace('\r', '\n').trim();
		List<String> result = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		for (String paragraph : normalized.split("\\n\\s*\\n|\\n")) {
			String value = paragraph.trim();
			if (value.isEmpty()) {
				continue;
			}
			if (current.length() > 0 && current.length() + value.length() + 1 > MAX_CHUNK_LENGTH) {
				result.add(current.toString());
				current.setLength(0);
			}
			while (value.length() > MAX_CHUNK_LENGTH) {
				if (current.length() > 0) {
					result.add(current.toString());
					current.setLength(0);
				}
				result.add(value.substring(0, MAX_CHUNK_LENGTH));
				value = value.substring(MAX_CHUNK_LENGTH);
			}
			if (!value.isEmpty()) {
				if (current.length() > 0) {
					current.append('\n');
				}
				current.append(value);
			}
		}
		if (current.length() > 0) {
			result.add(current.toString());
		}
		return result;
	}

	private static void requireText(String value, String message) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(message);
		}
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	public record DocumentCommand(
			String knowledgeBaseId,
			String title,
			String content) {
	}

	public record SearchResult(
			String documentId,
			String documentTitle,
			String originalFilename,
			Integer chunkIndex,
			String content) {
	}

	public record AssistantAnswer(
			String answer,
			List<SearchResult> references,
			boolean modelGenerated) {
	}
}
