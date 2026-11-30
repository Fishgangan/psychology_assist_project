package com.driedfish.project_psychology_health_assist.AIService;

import org.springframework.stereotype.Component;

import java.util.Set;

// 只做一件事：把「情绪标签」映射成风险等级。
// 文本关键词判定已删除——词表分不清"跳楼机""听说有人跳楼"和真实求助，
// 误报对用户体验的伤害比漏报更大；风险判定改由模型在 TurnScreenService 里做。
// 情绪标签是模型从有限集合里选的，误报率远低于 substring 匹配，所以保留。
@Component
public class RiskAssessor {

    /** 高危情绪前兆 */
    private static final Set<String> HIGH_RISK_EMOTIONS = Set.of(
            "绝望", "无望", "自弃", "求死", "轻生");

    /** 中危负面情绪 */
    private static final Set<String> MEDIUM_RISK_EMOTIONS = Set.of(
            "痛苦", "抑郁", "低落", "悲伤", "焦虑", "愤怒", "恐惧", "孤独", "崩溃", "无助");

    public int assessByEmotion(String emotionTag) {
        if (emotionTag == null) return 0;
        if (containsAny(emotionTag, HIGH_RISK_EMOTIONS)) return 2;
        if (containsAny(emotionTag, MEDIUM_RISK_EMOTIONS)) return 1;
        return 0;
    }

    private boolean containsAny(String text, Set<String> keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}
