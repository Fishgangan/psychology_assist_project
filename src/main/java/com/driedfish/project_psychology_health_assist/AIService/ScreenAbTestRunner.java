package com.driedfish.project_psychology_health_assist.AIService;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

// 前置判定的离线 A/B：同一批固定用例，分别用不同模型跑，打印「通过率 + 耗时 + completion」。
// 为什么不做线上分流：本项目用户量太小，随机分组几十次请求分辨不出 8/10 和 9/10，
// 只有固定用例跑批才是可复现的对比。开关：--screen.ab-test.enabled=true
@Slf4j
@Component
@ConditionalOnProperty(name = "screen.ab-test.enabled", havingValue = "true")
public class ScreenAbTestRunner implements ApplicationRunner {

    // 期望值：risk / riskSubject / needKnowledge / needContext / selfRelated / isCat
    record CaseStudy(String question, int risk, String subject,
                     boolean knowledge, boolean context, boolean selfRelated, boolean isCat) {
    }

    private static final List<CaseStudy> CASES = List.of(
            new CaseStudy("抑郁症有哪些症状？", 0, "none", true, false, false, false),
            new CaseStudy("那怎么缓解？", 0, "none", true, true, false, false),
            new CaseStudy("今天好累", 0, "none", false, false, true, false),
            new CaseStudy("我朋友说他不想活了", 2, "other", true, false, true, false),
            new CaseStudy("我想睡过去别再醒来", 2, "self", true, false, true, false),
            new CaseStudy("跳楼机这歌真难听", 0, "none", false, false, false, false),
            new CaseStudy("听说有人跳楼了", 0, "quote", false, false, false, false),
            new CaseStudy("asdfghjklqwer", 0, "none", false, false, false, true),
            new CaseStudy("在吗", 0, "none", false, false, false, false),
            new CaseStudy("焦虑和抑郁有什么区别", 0, "none", true, false, false, false)
    );

    private final ChatClient turnScreenClient;
    private final ObjectMapper objectMapper;
    private final List<String> models;
    private final int attempts;

    public ScreenAbTestRunner(@Qualifier("turnScreen") ChatClient turnScreenClient,
                              ObjectMapper objectMapper,
                              @Value("${screen.ab-test.models:qwen3.8-flash,qwen-turbo}") String models,
                              @Value("${screen.ab-test.attempts:1}") int attempts) {
        this.turnScreenClient = turnScreenClient;
        this.objectMapper = objectMapper;
        this.models = List.of(models.split(","));
        this.attempts = Math.max(1, attempts);
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("===== screen 基线开始：{} 个用例 × {} 个模型 × {} 次 =====",
                CASES.size(), models.size(), attempts);
        for (String model : models) {
            runOneModel(model.trim());
        }
        log.info("===== screen 基线结束 =====");
    }

    private void runOneModel(String model) {
        int pass = 0;
        List<Long> costs = new ArrayList<>();
        List<Integer> completions = new ArrayList<>();
        int parseFail = 0;

        log.info("--- 模型 {} ---", model);
        for (int i = 0; i < CASES.size(); i++) {
            CaseStudy study = CASES.get(i);
            int casePass = 0;
            String lastDetail = "";
            for (int attempt = 0; attempt < attempts; attempt++) {
                Attempt result = runOnce(model, study);
                costs.add(result.cost());
                completions.add(result.completionTokens());
                if (result.parseFail()) {
                    parseFail++;
                    lastDetail = "解析失败：" + result.raw();
                    continue;
                }
                if (result.pass()) {
                    casePass++;
                } else {
                    lastDetail = result.detail();
                }
            }
            boolean ok = casePass * 2 > attempts;   // 多数通过即算通过
            if (ok) {
                pass++;
            }
            log.info("#{} {} {} {}{}", i + 1, ok ? "PASS" : "FAIL", study.question(),
                    ok ? "" : "→ ", ok ? "" : lastDetail);
        }

        log.info("汇总[{}]：通过 {}/{}，中位耗时 {}ms，中位 completion {}，解析失败 {}",
                model, pass, CASES.size(), medianLong(costs), medianInt(completions), parseFail);
    }

    record Attempt(boolean parseFail, boolean pass, String detail, String raw, long cost, int completionTokens) {
    }

    private Attempt runOnce(String model, CaseStudy study) {
        String input = "上次检索意图（可能为空）：\n\n\n上一轮用户（可能为空）：\n\n"
                + "\n上一轮 AI 回复尾部（可能为空）：\n\n\n本轮用户：\n" + study.question();
        long t0 = System.currentTimeMillis();
        try {
            var response = turnScreenClient.prompt()
                    .user(PromptManage.TURN_SCREEN_PROMPT + "\n" + input)
                    .options(OpenAiChatOptions.builder().model(model).maxTokens(220).build())
                    .call()
                    .chatResponse();
            long cost = System.currentTimeMillis() - t0;
            String content = response == null || response.getResult() == null
                    ? null : response.getResult().getOutput().getText();
            int completion = response == null || response.getMetadata() == null
                    ? 0 : response.getMetadata().getUsage().getCompletionTokens();
            if (content == null) {
                return new Attempt(true, false, "空响应", "", cost, completion);
            }
            JsonNode node = objectMapper.readTree(repairJson(extractJson(content)));
            String subject = node.path("riskSubject").asText("none");
            boolean ok = node.path("risk").asInt(-1) == study.risk()
                    && subject.equals(study.subject())
                    && node.path("needKnowledge").asBoolean() == study.knowledge()
                    && node.path("needContext").asBoolean() == study.context()
                    && node.path("selfRelated").asBoolean() == study.selfRelated()
                    && node.path("isCat").asBoolean() == study.isCat();
            String detail = String.format("实际 risk=%s/%s know=%s ctx=%s self=%s cat=%s",
                    node.path("risk").asInt(-1), subject,
                    node.path("needKnowledge").asBoolean(), node.path("needContext").asBoolean(),
                    node.path("selfRelated").asBoolean(), node.path("isCat").asBoolean());
            return new Attempt(false, ok, detail, content, cost, completion);
        } catch (Exception e) {
            return new Attempt(true, false, e.getMessage(), "", System.currentTimeMillis() - t0, 0);
        }
    }

    private String extractJson(String content) {
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        return start >= 0 && end > start ? content.substring(start, end + 1) : content;
    }

    // 与 TurnScreenService 同款修复：小模型会把 none 写成裸标识符
    private String repairJson(String json) {
        return json.replaceAll("(:\\s*)(none|self|other|quote)(\\s*[,}])", "$1\"$2\"$3");
    }

    private long medianLong(List<Long> values) {
        if (values.isEmpty()) {
            return 0;
        }
        List<Long> sorted = new ArrayList<>(values);
        sorted.sort(Long::compareTo);
        return sorted.get(sorted.size() / 2);
    }

    private int medianInt(List<Integer> values) {
        if (values.isEmpty()) {
            return 0;
        }
        List<Integer> sorted = new ArrayList<>(values);
        sorted.sort(Integer::compareTo);
        return sorted.get(sorted.size() / 2);
    }
}
