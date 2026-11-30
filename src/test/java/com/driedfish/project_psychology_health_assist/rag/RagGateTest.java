package com.driedfish.project_psychology_health_assist.rag;

import com.driedfish.project_psychology_health_assist.AIService.RiskAssessor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 词表兜底门控的测试：TurnScreen 调用失败时走的就是这套规则
class RagGateTest {

    private final RagGate gate = new RagGate();

    @Test
    @DisplayName("危机表达：不含知识信号词，不检索（危机话术由模型判定）")
    void 危机不检索() {
        assertFalse(gate.shouldRetrieve("我想自杀"));
        assertFalse(gate.shouldRetrieve("活着没意思，想结束生命"));
    }

    @Test
    @DisplayName("知识型提问：检索")
    void 知识型检索() {
        assertTrue(gate.shouldRetrieve("抑郁症有哪些症状"));
        assertTrue(gate.shouldRetrieve("焦虑症怎么治疗"));
        assertTrue(gate.shouldRetrieve("心理治疗和吃药有什么区别"));
    }

    @Test
    @DisplayName("闲聊与纯情绪：不检索")
    void 闲聊不检索() {
        assertFalse(gate.shouldRetrieve("今天好累"));
        assertFalse(gate.shouldRetrieve("在吗"));
    }

    @Test
    @DisplayName("空值：不检索")
    void 空值不检索() {
        assertFalse(gate.shouldRetrieve(null));
        assertFalse(gate.shouldRetrieve("   "));
    }
}
