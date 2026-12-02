package com.driedfish.project_psychology_health_assist.AIService;

import com.driedfish.project_psychology_health_assist.enumClass.RiskSubject;
import com.driedfish.project_psychology_health_assist.rag.RagGate;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

// 回合前置判定：一次轻量模型调用，同时产出「风险等级/主体」「要不要检索」「检索词」「是否涉及自身」。
// 为什么不用关键词：词表分不清跳楼机、新闻转述和真实求助，误报比漏报更伤用户体验。
// 为什么放在生成之前：现有风险分级是流结束后才跑，对当轮回复没有约束力。
// 失败时按"无风险"处理，系统提示词里的危机红线仍然生效。
@Slf4j
@Service
public class TurnScreenService {

    // 乱码判定的最短长度：太短的输入（"？"、"嗯"、"在吗"、单个表情）根本没有"看不懂"的余地，
    // 小模型容易把标点判成乱码，这里直接按长度拦掉，不让模型碰
    private static final int MIN_CAT_CHARS = 6;

    private final ChatClient turnScreenClient;
    private final RagGate ragGate;
    private final ObjectMapper objectMapper;

    public TurnScreenService(@Qualifier("turnScreen") ChatClient turnScreenClient,
                             RagGate ragGate,
                             ObjectMapper objectMapper) {
        this.turnScreenClient = turnScreenClient;
        this.ragGate = ragGate;
        this.objectMapper = objectMapper;
    }

    public record TurnScreen(int risk,
                             boolean needKnowledge,
                             boolean needContext,
                             String searchQuery,
                             boolean selfRelated,
                             RiskSubject riskSubject,
                             boolean isCat) {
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

    // 模型返回的原始 JSON 结构：riskSubject 用字符串接，再由 RiskSubject.fromCode 收敛，
    // 免得模型大小写/拼写飘了直接抛反序列化异常
    record RawScreen(int risk,
                     boolean needKnowledge,
                     boolean needContext,
                     String searchQuery,
                     boolean selfRelated,
                     String riskSubject,
                     Boolean isCat) {
    }

    // context：上一轮用户消息、上一轮 AI 回复尾部、上一轮检索意图，用来判断本轮是否依赖上文
    public TurnScreen screen(String userMessage, ScreenContext context) {
        TurnScreen result = doScreen(userMessage, context);
        log.info("前置判定：risk={} subject={} needKnowledge={} needContext={} selfRelated={} searchQuery={} isCat={}",
                result.risk(), result.riskSubject(), result.needKnowledge(), result.needContext(),
                result.selfRelated(), result.searchQuery(), result.isCat());
        return result;
    }

    // ========================== 以下为私有方法 ==========================

    // 调用模型解析前置意图
    private TurnScreen doScreen(String userMessage, ScreenContext context) {
        String input = "上次检索意图（可能为空）：\n" + context.lastIntent()
                + "\n\n上一轮用户（可能为空）：\n" + context.lastUserUtterance()
                + "\n\n上一轮 AI 回复尾部（可能为空）：\n" + context.lastAiTail()
                + "\n\n本轮用户：\n" + userMessage;
        try {
            long t0 = System.currentTimeMillis();
            ChatResponse response = turnScreenClient.prompt()
                    .user(PromptManage.TURN_SCREEN_PROMPT + "\n" + input)
                    // 判定结果只是个小 JSON，限制输出避免模型啰嗦（之前实测 324 个 completion token）
                    .options(OpenAiChatOptions.builder().maxTokens(220).build())
                    .call()
                    .chatResponse();
            long cost = System.currentTimeMillis() - t0;
            String content = response == null || response.getResult() == null
                    ? null : response.getResult().getOutput().getText();
            // 排查埋点：确认请求真的打到了 yml 里配置的供应商与模型
            if (response != null && response.getMetadata() != null) {
                log.info("screen 实际模型={} finishReason={}",
                        response.getMetadata().getModel(),
                        response.getResult() == null ? "null" : response.getResult().getMetadata().getFinishReason());
            }
            // 排查埋点：前置判定的耗时与 token 用量（稳定后删除）
            if (response != null && response.getMetadata() != null
                    && response.getMetadata().getUsage() != null) {
                log.info("screen 用量：耗时={}ms promptTokens={} completionTokens={}",
                        cost,
                        response.getMetadata().getUsage().getPromptTokens(),
                        response.getMetadata().getUsage().getCompletionTokens());
            } else {
                log.info("screen 用量：耗时={}ms（无 usage 信息）", cost);
            }
            // 看模型到底写了多长：带解释/缩进会明显变长
            if (content != null) {
                log.info("screen 原始输出 {} 字：{}", content.length(),
                        content.length() > 160 ? content.substring(0, 160) + "..." : content);
            }
            TurnScreen parsed = parse(content, userMessage);
            if (parsed != null) {
                return parsed;
            }
        } catch (Exception e) {
            log.warn("前置判定调用失败，按无风险处理", e);
        }
        // 回落：不做风险判断（词表误报太多，已删除），系统提示词里的危机红线仍在；检索词用原话
        return new TurnScreen(0, ragGate.shouldRetrieve(userMessage),
                false, userMessage, true, RiskSubject.NONE, false);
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
            String json = content.substring(start, end + 1);
            RawScreen screen = objectMapper.readValue(repairJson(json), RawScreen.class);
            // 模型可能给出越界值，收敛到 0~2
            int risk = Math.max(0, Math.min(2, screen.risk()));
            // 需要检索但没给查询词时，退回原话
            String query = StringUtils.hasText(screen.searchQuery()) ? screen.searchQuery() : userMessage;
            boolean isCat = screen.isCat() != null && screen.isCat()
                    && userMessage.strip().length() >= MIN_CAT_CHARS;
            return new TurnScreen(risk, screen.needKnowledge(), screen.needContext(), query,
                    screen.selfRelated(), RiskSubject.fromCode(screen.riskSubject()), isCat);
        } catch (Exception e) {
            log.warn("前置判定 JSON 解析失败：{}", content);
            return null;
        }
    }

    // 小模型偶尔把字符串值写成裸标识符（"riskSubject":none），补上引号再解析。
    // 只匹配「冒号后紧跟这几个固定取值」的情况，不会误伤正文里的文字。
    private String repairJson(String json) {
        return json.replaceAll("(:\\s*)(none|self|other|quote)(\\s*[,}])", "$1\"$2\"$3");
    }
}
