package com.driedfish.project_psychology_health_assist.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 只测解析与降级：不真的发 HTTP
class RerankServiceTest {

    private RerankService service(boolean enabled) {
        // base-url 指向不存在的地址：只要不触发调用就说明降级生效
        return new RerankService("http://127.0.0.1:1", "test-key", "test-model",
                enabled, 500, new ObjectMapper());
    }

    private List<Document> candidates() {
        return List.of(
                new Document("d0", "文档0", Map.of()),
                new Document("d1", "文档1", Map.of()),
                new Document("d2", "文档2", Map.of()),
                new Document("d3", "文档3", Map.of()));
    }

    @Test
    @DisplayName("按 relevance_score 降序返回全部候选（排序不截断）")
    void 解析并按分数排序() {
        String json = """
                {"results":[
                  {"index":2,"relevance_score":0.91},
                  {"index":0,"relevance_score":0.75},
                  {"index":3,"relevance_score":0.42}
                ]}
                """;

        List<Document> ranked = service(true).parseResponse(json, candidates());

        assertEquals(3, ranked.size());
        assertEquals("文档2", ranked.get(0).getText());
        assertEquals("文档0", ranked.get(1).getText());
        assertEquals("文档3", ranked.get(2).getText());
    }

    @Test
    @DisplayName("index 越界的条目被跳过")
    void 越界索引跳过() {
        String json = """
                {"results":[{"index":9,"relevance_score":0.9},{"index":1,"relevance_score":0.8}]}
                """;

        List<Document> ranked = service(true).parseResponse(json, candidates());

        assertEquals(1, ranked.size());
        assertEquals("文档1", ranked.get(0).getText());
    }

    @Test
    @DisplayName("没有 results 字段：返回空，由调用方退回向量顺序")
    void 空结果() {
        assertTrue(service(true).parseResponse("{\"id\":\"x\"}", candidates()).isEmpty());
    }

    @Test
    @DisplayName("非法 JSON：返回空，不抛异常")
    void 非法JSON() {
        assertTrue(service(true).parseResponse("{oops", candidates()).isEmpty());
    }

    @Test
    @DisplayName("关闭 rerank：原样返回候选，不发请求")
    void 关闭时退回原顺序() {
        List<Document> result = service(false).rerank("查询", candidates());

        assertEquals(4, result.size());
        assertEquals("文档0", result.get(0).getText());
    }

    @Test
    @DisplayName("候选只有 1 条：不调用 rerank")
    void 单条候选直接返回() {
        List<Document> one = List.of(new Document("d0", "唯一", Map.of()));
        assertEquals(1, service(true).rerank("查询", one).size());
    }
}
