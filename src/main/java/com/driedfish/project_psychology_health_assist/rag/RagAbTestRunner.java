package com.driedfish.project_psychology_health_assist.rag;

import com.driedfish.project_psychology_health_assist.AIService.TurnScreenService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 一次性实验：比较检索词（原话 / 改写 / 混合）与来源优先级的影响。
 *
 * <p>每题 × 每种检索词：先粗召回 10，再 rerank 排序，最后按来源优先级选 3。
 * 同时打印「rerank 原始 top3」和「实际注入 top3」，看优先级有没有把更相关的块挤掉。</p>
 *
 * <p>只在启动参数带 {@code --rag.ab-test.enabled=true} 时存在。</p>
 */
@Component
@ConditionalOnProperty(name = "rag.ab-test.enabled", havingValue = "true")
@RequiredArgsConstructor
public class RagAbTestRunner implements ApplicationRunner {

    // expected 为空串表示"没有预期答案"，只观察检索行为，不计入命中率
    private record CaseStudy(String question, String expected, boolean chinese) {
    }

    private static final List<CaseStudy> CASES = List.of(
            // ---- 中文 ----
            new CaseStudy("抑郁症有哪些症状？", "depression.md#2", true),
            new CaseStudy("我最近总睡不好觉", "mental-health-literacy-10.md#4", true),
            new CaseStudy("焦虑症怎么治疗？", "anxiety.md", true),
            new CaseStudy("心理治疗和吃药哪个先？", "depression.md", true),
            new CaseStudy("双相和抑郁有什么区别", "bipolar-disorder.md", true),
            new CaseStudy("认知行为疗法是什么", "", true),
            // ---- 英文（验证跨语言：原话是英文，改写是中文）----
            new CaseStudy("What are the symptoms of depression?", "depression.md#2", false),
            new CaseStudy("I can't fall asleep at night, what should I do?", "mental-health-literacy-10.md", false),
            new CaseStudy("How is anxiety disorder treated?", "anxiety.md", false),
            new CaseStudy("My roommate stays alone all day, is he depressed?", "adolescent-mental-health.md", false)
    );

    private static final int RECALL = 10;
    private static final int SHOW = 3;

    private final VectorStore vectorStore;
    private final RerankService rerankService;
    private final RagContextService ragContextService;
    private final TurnScreenService turnScreenService;

    @Override
    public void run(ApplicationArguments args) {
        // 模式 -> {rerankTop1 命中, 注入Top1 命中, 被优先级改变排名的题数}
        Map<String, int[]> stats = new LinkedHashMap<>();
        boolean metadataPrinted = false;

        for (CaseStudy item : CASES) {
            String rewrite = turnScreenService.screen(item.question(), TurnScreenService.ScreenContext.empty()).searchQuery();
            for (Map.Entry<String, String> query : queries(item.question(), rewrite).entrySet()) {
                List<Document> ranked = rerankService.rerank(query.getValue(),
                        vectorStore.similaritySearch(
                                SearchRequest.builder().query(query.getValue()).topK(RECALL).build()));
                List<Document> injected = ragContextService.selectByPriority(ranked);

                // 诊断用：只打第一条的 metadata，确认 source 字段到底叫什么、有没有值
                if (!metadataPrinted && !ranked.isEmpty()) {
                    System.out.println("   [诊断] 首条 metadata = " + ranked.get(0).getMetadata());
                    metadataPrinted = true;
                }

                boolean rankedTop1 = hit(ranked, item.expected(), 1);
                boolean injectedTop1 = hit(injected, item.expected(), 1);
                boolean changed = !sameTop(ranked, injected);

                int[] stat = stats.computeIfAbsent(query.getKey(), k -> new int[3]);
                stat[0] += rankedTop1 ? 1 : 0;
                stat[1] += injectedTop1 ? 1 : 0;
                stat[2] += changed ? 1 : 0;

                System.out.printf("%n[%s] %s%n", query.getKey(), item.question());
                System.out.printf("   query   : %s%n", query.getValue());
                System.out.printf("   rerank  : %s%n", brief(ranked, item.expected()));
                System.out.printf("   实际注入: %s%s%n", brief(injected, item.expected()),
                        changed ? "   <== 优先级调整了顺序" : "");
            }
        }

        System.out.printf("%n===== 汇总（中文 6 题 + 英文 4 题） =====%n");
        stats.forEach((mode, s) -> System.out.printf("%-8s rerankTop1 %d/%d  注入Top1 %d/%d  被优先级改动 %d 题%n",
                mode, s[0], CASES.size(), s[1], CASES.size(), s[2]));
    }

    private Map<String, String> queries(String question, String rewrite) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("A-原话", question.strip());
        map.put("B-改写", StringUtils.hasText(rewrite) ? rewrite : question);
        map.put("C-混合", StringUtils.hasText(rewrite) && !question.contains(rewrite)
                ? question + " " + rewrite
                : question);
        return map;
    }

    private String brief(List<Document> docs, String expected) {
        return docs.stream()
                .limit(SHOW)
                .map(doc -> doc.getId() + (expected.isEmpty() || !matches(doc.getId(), expected) ? "" : "✓"))
                .collect(Collectors.joining(" | "));
    }

    private boolean hit(List<Document> docs, String expected, int n) {
        if (expected.isEmpty()) {
            return false;
        }
        return docs.stream().limit(n).anyMatch(doc -> matches(doc.getId(), expected));
    }

    private boolean sameTop(List<Document> a, List<Document> b) {
        List<String> topA = a.stream().limit(SHOW).map(Document::getId).toList();
        List<String> topB = b.stream().limit(SHOW).map(Document::getId).toList();
        return topA.equals(topB);
    }

    // 前缀匹配：expected 为 depression.md 时，depression.md#3 也算命中
    private boolean matches(String id, String expected) {
        return id != null && (id.equals(expected) || id.startsWith(expected));
    }
}
