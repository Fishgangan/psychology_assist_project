package com.driedfish.project_psychology_health_assist.rag.chunk;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 切块测试：验证按 ## 切、标题注入、id 稳定
class MarkdownHeadingChunkerTest {

    private final MarkdownHeadingChunker chunker = new MarkdownHeadingChunker();

    @Test
    @DisplayName("按二级标题切块：两个小节 → 两个块，id 稳定为 source#序号")
    void 按标题切块() {
        String markdown = """
                # 测试文档

                ## 第一节
                第一节正文内容。

                ## 第二节
                第二节正文内容。
                """;

        List<Document> docs = chunker.split(markdown, Map.of("source", "test.md"));

        assertEquals(2, docs.size());
        assertEquals("test.md#0", docs.get(0).getId());
        assertEquals("test.md#1", docs.get(1).getId());
        assertEquals("第一节", docs.get(0).getMetadata().get("section"));
        assertTrue(docs.get(0).getText().contains("《测试文档》第一节"));
        assertTrue(docs.get(1).getText().contains("第二节正文内容"));
    }

    @Test
    @DisplayName("重复切同一份文档：id 相同（保证入库是覆盖而不是追加）")
    void 重复切块id稳定() {
        String markdown = """
                # 测试文档

                ## 一节
                正文。
                """;

        List<Document> first = chunker.split(markdown, Map.of("source", "same.md"));
        List<Document> second = chunker.split(markdown, Map.of("source", "same.md"));

        assertEquals(first.get(0).getId(), second.get(0).getId());
    }

    @Test
    @DisplayName("没有一级标题时用文件名兜底")
    void 无标题用source兜底() {
        String markdown = """
                ## 只有小节
                正文。
                """;

        List<Document> docs = chunker.split(markdown, Map.of("source", "fallback.md"));

        assertTrue(docs.get(0).getText().startsWith("《fallback.md》"));
    }

    @Test
    @DisplayName("空文档：不产生块")
    void 空文档不产块() {
        assertTrue(chunker.split("", Map.of("source", "empty.md")).isEmpty());
    }
}
