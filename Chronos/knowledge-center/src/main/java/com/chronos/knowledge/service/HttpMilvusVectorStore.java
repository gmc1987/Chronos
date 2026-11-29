package com.chronos.knowledge.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;

/**
 * Milvus REST adapter. A collection is derived from the KB id, preventing
 * cross-tenant retrieval.
 */
@Component
public class HttpMilvusVectorStore implements MilvusVectorStore {
	private final String endpoint;
	private final RestClient client;
	private final ObjectMapper mapper;

	public HttpMilvusVectorStore(@Value("${chronos.milvus.endpoint:}") String endpoint, ObjectMapper mapper) {
		this.endpoint = endpoint == null ? "" : endpoint.replaceAll("/+$", "");
		this.client = RestClient.builder().baseUrl(this.endpoint).build();
		this.mapper = mapper;
	}

	@Override public boolean available() { return !endpoint.isBlank(); }
	@Override public void upsert(String base, String chunk, float[] vector) {
		if (!available()) throw new IllegalStateException("Milvus endpoint 未配置");
		String name = collection(base);
		ensureCollection(name, vector.length);
		requireSuccess("写入向量", post("entities/upsert", Map.of("collectionName", name,
				"data", List.of(Map.of("id", chunk, "vector", vector)))));
	}
	@Override public List<String> search(String base, float[] vector, int limit) {
		if (!available()) throw new IllegalStateException("Milvus endpoint 未配置");
		JsonNode root = post("entities/search", Map.of(
						"collectionName", collection(base),
						"data", List.of(vector),
						"annsField", "vector",
						"limit", limit,
						"outputFields", List.of("id"),
						"consistencyLevel", "Strong",
						"searchParams", Map.of("metric_type", "COSINE")));
		if (root != null && root.path("code").asInt(-1) == 100) {
			return List.of();
		}
		requireSuccess("检索向量", root);
		if (!root.path("data").isArray()) {
			throw new IllegalStateException("Milvus 未返回有效的检索结果");
		}
		List<String> ids = new ArrayList<>();
		for (JsonNode item : root.get("data")) {
			JsonNode id = item.get("id");
			if (id != null && !id.isNull()) {
				ids.add(id.asText());
			}
		}
		return ids;
	}
	@Override public void delete(String base, String chunk) {
		if (!available()) throw new IllegalStateException("Milvus endpoint 未配置");
		JsonNode result = post("entities/delete", Map.of(
				"collectionName", collection(base), "filter", "id == '" + chunk + "'"));
		if (result == null || result.path("code").asInt(-1) != 100) {
			requireSuccess("删除向量", result);
		}
	}

	private void ensureCollection(String name, int dimension) {
		JsonNode describe = post("collections/describe", Map.of("collectionName", name));
		if (describe == null || describe.path("code").asInt(-1) != 100) {
			requireSuccess("检查向量集合", describe);
			return;
		}
		requireSuccess("创建向量集合", post("collections/create", Map.of(
						"collectionName", name,
						"schema", java.util.Map.of(
								"enableDynamicField", false,
								"fields", List.of(
										java.util.Map.of(
												"fieldName", "id",
												"dataType", "VarChar",
												"isPrimary", true,
												"elementTypeParams", java.util.Map.of("max_length", "128")),
										java.util.Map.of(
												"fieldName", "vector",
												"dataType", "FloatVector",
												"elementTypeParams", java.util.Map.of("dim", String.valueOf(dimension))))),
						"indexParams", List.of(java.util.Map.of(
								"fieldName", "vector",
								"indexName", "vector_index",
								"metricType", "COSINE",
								"indexType", "AUTOINDEX")))));
	}

	private JsonNode post(String operation, Map<String, ?> body) {
		String response = client.post().uri("/v2/vectordb/" + operation).body(body).retrieve().body(String.class);
		try {
			return response == null ? null : mapper.readTree(response);
		} catch (JsonProcessingException exception) {
			throw new IllegalStateException("Milvus 返回了无效的 JSON", exception);
		}
	}

	private void requireSuccess(String operation, JsonNode result) {
		// Milvus reports application failures in the JSON body even with HTTP 200.
		int code = result == null ? -1 : result.path("code").asInt(-1);
		if (code != 0) {
			throw new IllegalStateException("Milvus " + operation + "失败（code=" + code + "）");
		}
	}

	private String collection(String id) { return "kb_" + id.replaceAll("[^a-zA-Z0-9_]", "_"); }
}
