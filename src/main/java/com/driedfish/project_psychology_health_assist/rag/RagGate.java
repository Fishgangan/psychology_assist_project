package com.driedfish.project_psychology_health_assist.rag;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Set;

// 检索门控的兜底：只在 TurnScreen 调用失败时用。
// 只认知识型信号词——危机判定已经交给模型，词表不参与风险判断。
@Component
public class RagGate {

    // 知识型提问的信号词，命中任意一个才查知识库
    private static final Set<String> KNOWLEDGE_HINTS = Set.of(
            "症状", "表现", "治疗", "诊断", "原因", "副作用", "预防", "缓解",
            "是什么", "什么是", "为什么", "怎么办", "怎么治", "区别", "判断",
            "标准", "算不算", "是不是病", "正常吗", "多久", "疗法", "药物", "心理治疗");

    public boolean shouldRetrieve(String userMessage) {
        if (!StringUtils.hasText(userMessage)) {
            return false;
        }
        return KNOWLEDGE_HINTS.stream().anyMatch(userMessage.strip()::contains);
    }
}
