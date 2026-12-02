package com.driedfish.project_psychology_health_assist.rag;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 检索编排测试：召回 → rerank → 拼上下文 + 出处，全部用 mock
@ExtendWith(MockitoExtension.class)
class RagContextServiceTest {

    @Mock
    private VectorStore vectorStore;
    @Mock
    private RerankService rerankService;

    private RagContextService service;

    @BeforeEach
    void setUp() {
        service = new RagContextService(vectorStore, rerankService, 10);
    }

    @Test
    @DisplayName("有 searchQuery 就用它，不用原话")
    void 优先用searchQuery() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        service.buildContext("我最近总睡不好", "失眠缓解方法");

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertEquals("失眠缓解方法", captor.getValue().getQuery());
        assertEquals(10, captor.getValue().getTopK());
    }

    @Test
    @DisplayName("零信息的追问：靠模型解析出的检索词，原话不能直接用")
    void 追问用解析后的检索词() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        service.buildContext("然后呢", "失眠缓解步骤");

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertEquals("失眠缓解步骤", captor.getValue().getQuery());
    }

    @Test
    @DisplayName("searchQuery 为空：退回原话，不能什么都不查")
    void 空searchQuery退回原话() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        service.buildContext("I feel tired", "");

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertEquals("I feel tired", captor.getValue().getQuery());
    }

    @Test
    @DisplayName("原话和 searchQuery 都为空：不检索")
    void 都为空不检索() {
        assertNull(service.buildContext("", ""));
    }

    @Test
    @DisplayName("正常链路：rerank 结果被拼成参考资料，并带上出处")
    void 拼装参考资料() {
        List<Document> recalled = List.of(
                new Document("d0", "文档0", Map.of()), new Document("d1", "文档1", Map.of()));
        List<Document> reranked = List.of(new Document("d1", "文档1", Map.of()));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(recalled);
        when(rerankService.rerank(any(), any())).thenReturn(reranked);

        RagContextService.RagResult result = service.buildContext("失眠", "失眠");

        assertNotNull(result);
        String context = result.context();
        assertTrue(context.contains("文档1"));
        // 资料仍拼在 user 消息里，但用标签包住，并要求不复述、不提"资料"这类词
        assertTrue(context.contains("<retrieved_context>"));
        assertTrue(context.contains("禁止逐字复述"));
        // 出处与注入内容一一对应（M7）
        assertEquals(1, result.sources().size());
        assertEquals("d1", result.sources().getFirst().source());
    }

    @Test
    @DisplayName("出处优先取 metadata，缺失时用 id 前缀兜底")
    void 出处metadata缺失用id兜底() {
        Document withMeta = new Document("who/depression.md#2", "WHO 文档",
                Map.of("source", "who/depression.md", "title", "抑郁障碍", "section", "常见症状"));
        Document withoutMeta = new Document("psychology_data.txt#1", "问答语料", Map.of());
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(withMeta, withoutMeta));
        when(rerankService.rerank(any(), any())).thenReturn(List.of(withMeta, withoutMeta));

        RagContextService.RagResult result = service.buildContext("抑郁", "抑郁");

        assertNotNull(result);
        assertEquals(2, result.sources().size());
        RagContextService.SourceRef first = result.sources().getFirst();
        assertEquals("抑郁障碍", first.title());
        assertEquals("who/depression.md", first.source());
        assertEquals("常见症状", first.section());
        RagContextService.SourceRef second = result.sources().get(1);
        // metadata 全缺：来源退回 id 前缀，标题退回来源，章节为空串（不能是 null）
        assertEquals("psychology_data.txt", second.source());
        assertEquals("psychology_data.txt", second.title());
        assertEquals("", second.section());
    }

    @Test
    @DisplayName("召回为空：不注入")
    void 召回为空() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        assertNull(service.buildContext("失眠", "失眠"));
    }

    @Test
    @DisplayName("rerank 结果为空：不注入（宁可没有，也不塞无关资料）")
    void rerank为空() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(new Document("d0", "文档0", Map.of())));
        when(rerankService.rerank(any(), any())).thenReturn(List.of());

        assertNull(service.buildContext("失眠", "失眠"));
    }

    @Test
    @DisplayName("来源优先级：按 metadata.source 判断问答语料")
    void 权威文档优先() {
        Document qa1 = new Document("qa1", "问答语料1", Map.of("source", "psychology_data.txt"));
        Document qa2 = new Document("qa2", "问答语料2", Map.of("source", "psychology_data.txt"));
        Document who = new Document("who1", "WHO权威文档", Map.of("source", "depression.md"));
        // rerank 把问答语料排在了前面
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(qa1, who, qa2));
        when(rerankService.rerank(any(), any())).thenReturn(List.of(qa1, who, qa2));

        RagContextService.RagResult result = service.buildContext("失眠", "失眠");

        assertNotNull(result);
        String context = result.context();
        // WHO 应排在第一段，问答语料补在后面
        assertTrue(context.indexOf("WHO权威文档") < context.indexOf("问答语料1"),
                "权威文档应排在问答语料之前");
    }

    @Test
    @DisplayName("metadata 缺 source 时用 id 前缀兜底")
    void 无metadata用id兜底() {
        Document qa = new Document("psychology_data.txt#9", "问答语料", Map.of());
        Document who = new Document("depression.md#2", "WHO权威文档", Map.of());
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(qa, who));
        when(rerankService.rerank(any(), any())).thenReturn(List.of(qa, who));

        RagContextService.RagResult result = service.buildContext("失眠", "失眠");

        assertNotNull(result);
        String context = result.context();
        assertTrue(context.indexOf("WHO权威文档") < context.indexOf("问答语料"),
                "id 兜底也要能识别出问答语料");
    }

    @Test
    @DisplayName("只有问答语料时仍然注入（兜底生效）")
    void 只有问答语料也注入() {
        Document qa = new Document("psychology_data.txt#1", "问答语料1", Map.of());
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(qa));
        when(rerankService.rerank(any(), any())).thenReturn(List.of(qa));

        RagContextService.RagResult result = service.buildContext("失眠", "失眠");

        assertNotNull(result);
        assertTrue(result.context().contains("问答语料1"));
    }

    @Test
    @DisplayName("检索异常：降级为不注入")
    void 检索异常降级() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenThrow(new RuntimeException("redis down"));

        assertNull(service.buildContext("失眠", "失眠"));
    }
}
