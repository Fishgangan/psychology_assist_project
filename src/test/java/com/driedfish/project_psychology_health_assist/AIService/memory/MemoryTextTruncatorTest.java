package com.driedfish.project_psychology_health_assist.AIService.memory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 纯函数测试：不依赖 Spring、无 IO，跑得最快的一类测试
class MemoryTextTruncatorTest {

    @Test
    @DisplayName("null 返回空串")
    void null返回空串() {
        assertEquals("", MemoryTextTruncator.headAndTail(null, 100));
    }

    @Test
    @DisplayName("短文本原样返回（去掉首尾空白）")
    void 短文本原样返回() {
        assertEquals("我有点累。", MemoryTextTruncator.headAndTail("  我有点累。  ", 100));
    }

    @Test
    @DisplayName("长文本截断后不超过 maxChars，并带省略标记")
    void 长文本不超过上限() {
        String text = "第一句话在这里说明情况。".repeat(40);

        String out = MemoryTextTruncator.headAndTail(text, 100);

        assertTrue(out.length() <= 100, "长度应不超过 100，实际 " + out.length());
        assertTrue(out.contains("…"), "中间应有省略标记");
        assertTrue(text.startsWith(out.substring(0, 10)), "开头应来自原文");
    }

    @Test
    @DisplayName("无标点长文本：硬切且不超过上限")
    void 无标点长文本硬切() {
        String text = "啊".repeat(300);

        String out = MemoryTextTruncator.headAndTail(text, 50);

        assertTrue(out.length() <= 50, "长度应不超过 50，实际 " + out.length());
        assertTrue(out.contains("…"));
    }

    @Test
    @DisplayName("maxChars 非法（<=0）时直接返回原文本，避免截出空串")
    void 非法上限返回原文() {
        String text = "一段不算长的文本。";
        assertEquals(text, MemoryTextTruncator.headAndTail(text, 0));
    }

    @Test
    @DisplayName("结尾的引导式提问应被保留（尾段生效）")
    void 保留结尾提问() {
        String text = "这一段是铺垫，说明你最近的状态。" + "中间还有很多分析内容。".repeat(10)
                + "你愿意多说说吗？";

        String out = MemoryTextTruncator.headAndTail(text, 80);

        assertTrue(out.contains("你愿意多说说吗？"), "结尾的提问不能被截掉");
    }
}
