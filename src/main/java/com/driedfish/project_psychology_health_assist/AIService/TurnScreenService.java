package com.driedfish.project_psychology_health_assist.AIService;

import com.driedfish.project_psychology_health_assist.rag.RagGate;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

// 回合前置判定：一次轻量模型调用，同时产出「风险等级」「要不要检索」「检索用的中文查询词」。
// 为什么不用关键词：词表覆盖不了外语、隐晦表达、第三人称叙述（"我室友说他不想活了"）。
// 为什么放在生成之前：现有风险分级是流结束后才跑，对当轮回复没有约束力。
// 失败时回落到关键词（RiskAssessor + RagGate），并用原话当查询词。
@Slf4j
@Service
public class TurnScreenService {

    public record TurnScreen(int risk, boolean needKnowledge, boolean needContext, String searchQuery, boolean selfRelated) {
    }

    // 判定所需的对话上下文：构造时就保证非 null，拼输入时不用再判空
    public record ScreenContext(String lastUserUtterance, String lastAiTail, String lastIntent) {
        public ScreenContext {
            lastUserUtterance = lastUserUtterance == null ? "" : lastUserUtterance;
            lastAiTail = lastAiTail == null ? "" : lastAiTail;
            lastIntent = lastIntent == null ? "" : lastIntent;
        }

        public static ScreenContext empty() {
            return new ScreenContext("", "", "");
        }
    }

    private final ChatClient turnScreenClient;
    private final RiskAssessor riskAssessor;
    private final RagGate ragGate;
    private final ObjectMapper objectMapper;

    public TurnScreenService(@Qualifier("turnScreen") ChatClient turnScreenClient,
                             RiskAssessor riskAssessor,
                             RagGate ragGate,
                             ObjectMapper objectMapper) {
        this.turnScreenClient = turnScreenClient;
        this.riskAssessor = riskAssessor;
        this.ragGate = ragGate;
        this.objectMapper = objectMapper;
    }

    // context：上一轮用户消息、上一轮 AI 回复尾部、上一轮检索意图，用来判断本轮是否依赖上文
    public TurnScreen screen(String userMessage, ScreenContext context) {
        TurnScreen result = doScreen(userMessage, context);
        log.info("前置判定：risk={} needKnowledge={} needContext={} selfRelated={} searchQuery={}",
                result.risk(), result.needKnowledge(), result.needContext(),
                result.selfRelated(), result.searchQuery());
        return result;
    }

    private TurnScreen doScreen(String userMessage, ScreenContext context) {
        String input = "上次检索意图（可能为空）：\n" + context.lastIntent()
                + "\n\n上一轮用户（可能为空）：\n" + context.lastUserUtterance()
                + "\n\n上一轮 AI 回复尾部（可能为空）：\n" + context.lastAiTail()
                + "\n\n本轮用户：\n" + userMessage;
        try {
            String content = turnScreenClient.prompt()
                    .user(PromptManage.TURN_SCREEN_PROMPT + "\n" + input)
                    .call()
                    .content();
            TurnScreen parsed = parse(content, userMessage);
            if (parsed != null) {
                return parsed;
            }
        } catch (Exception e) {
            log.warn("前置判定调用失败，回落关键词", e);
        }
        // 回落：词表判定，查询词用原话；判定失败时保守当作"涉及自身"，照常做情绪分析
        return new TurnScreen(riskAssessor.assess(userMessage), ragGate.shouldRetrieve(userMessage),
                false, userMessage, true);
    }

    private TurnScreen parse(String content, String userMessage) {
        if (!StringUtils.hasText(content)) {
            return null;
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            TurnScreen screen = objectMapper.readValue(content.substring(start, end + 1), TurnScreen.class);
            // 模型可能给出越界值，收敛到 0~2
            int risk = Math.max(0, Math.min(2, screen.risk()));
            // 需要检索但没给查询词时，退回原话
            String query = StringUtils.hasText(screen.searchQuery()) ? screen.searchQuery() : userMessage;
            return new TurnScreen(risk, screen.needKnowledge(), screen.needContext(), query, screen.selfRelated());
        } catch (Exception e) {
            log.warn("前置判定 JSON 解析失败：{}", content);
            return null;
        }
    }
}
