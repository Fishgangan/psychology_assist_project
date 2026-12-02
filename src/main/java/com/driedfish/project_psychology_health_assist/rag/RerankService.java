package com.driedfish.project_psychology_health_assist.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

// Rerank：向量粗召回 N 条后，用 cross-encoder 重新打分排序。
// 向量分只比"语义像不像"，rerank 比"能不能回答问题"——所以能剔掉"话题相关但意图不符"的块。
// 只负责排序，不负责选几条（选几条由上层按来源优先级决定）。
// 任何失败都退回原顺序，绝不让检索整条挂掉。
@Slf4j
@Service
public class RerankService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;
    private final boolean enabled;

    public RerankService(@Value("${rag.rerank.base-url:https://api.siliconflow.cn}") String baseUrl,
                         @Value("${rag.rerank.api-key:}") String apiKey,
                         @Value("${rag.rerank.model:BAAI/bge-reranker-v2-m3}") String model,
                         @Value("${rag.rerank.enabled:true}") boolean enabled,
                         @Value("${rag.rerank.timeout-ms:3000}") int timeoutMs,
                         ObjectMapper objectMapper) {
        this.model = model;
        this.enabled = enabled;
        this.objectMapper = objectMapper;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .build();
    }

    // 按相关性降序返回全部候选；失败或关闭时退回原顺序
    public List<Document> rerank(String query, List<Document> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        if (!enabled || candidates.size() <= 1 || !StringUtils.hasText(query)) {
            return candidates;
        }
        try {
            Map<String, Object> body = Map.of(
                    "model", model,
                    "query", query,
                    "documents", candidates.stream().map(Document::getText).toList(),
                    "top_n", candidates.size(),
                    "return_documents", false);
            String response = restClient.post()
                    .uri("/v1/rerank")
                    .body(body)
                    .retrieve()
                    .body(String.class);
            List<Document> ranked = parseResponse(response, candidates);
            if (ranked.isEmpty()) {
                log.warn("rerank 返回空结果，退回向量顺序");
                return candidates;
            }
            log.debug("rerank 完成：候选 {} 条，按相关性排序", candidates.size());
            return ranked;
        } catch (Exception e) {
            // 超时 / 5xx / 额度不足都走这里：宁可少排一次，也不能让对话没有参考资料
            log.warn("rerank 调用失败，退回向量顺序：{}", e.getMessage());
            return candidates;
        }
    }

    // 解析 {"results":[{"index":0,"relevance_score":0.93}, ...]}；按分数降序，返回全部
    // 单独拆出来是为了能脱离 HTTP 单测
    List<Document> parseResponse(String response, List<Document> candidates) {
        try {
            JsonNode root = objectMapper.readTree(response);
            JsonNode results = root.path("results");
            if (!results.isArray()) {
                // 第一次接入时最有用的一行：字段名猜错时把原始响应打出来
                log.warn("rerank 响应缺少 results 字段，原始响应：{}", response);
                return List.of();
            }
            List<Map.Entry<Integer, Double>> scored = new ArrayList<>();
            for (JsonNode item : results) {
                int index = item.path("index").asInt(-1);
                double score = item.path("relevance_score").asDouble(Double.MIN_VALUE);
                // 越界或缺失的 index 直接跳过，别让一条脏数据毁掉整批
                if (index >= 0 && index < candidates.size()) {
                    scored.add(Map.entry(index, score));
                }
            }
            return scored.stream()
                    .sorted(Map.Entry.<Integer, Double>comparingByValue(Comparator.reverseOrder()))
                    .map(entry -> candidates.get(entry.getKey()))
                    .toList();
        } catch (Exception e) {
            log.warn("rerank 响应解析失败：{}", response);
            return List.of();
        }
    }
}
