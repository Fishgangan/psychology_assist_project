package com.driedfish.project_psychology_health_assist.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

// RAG 检索：粗召回 → rerank → 拼「参考资料」。
// 用改写词而不是用户原话：口语化问句和英文提问都能落到同一套中文语料上。
// 任何一步失败都降级（不注入），对话不受影响。
@Slf4j
@Service
public class RagContextService {

    private final VectorStore vectorStore;
    private final RerankService rerankService;
    private final int recallTopK;
    private static final int MAX_CHUNK = 300;
    private static final int MAX_TOTAL = 900;
    // 注入几块
    private static final int TOP_N = 3;
    // 问答语料只做兜底：它对口语问题很敏感，但内容不如 WHO / 素养十条权威
    // 用 id 前缀判断而不是 metadata.source：
    // RedisVectorStore(1.0.3) 检索只回 distance / vector_score，入库时的自定义 metadata 全丢了
    private static final String QA_SOURCE = "psychology_data.txt";
    // 出现任意一个中文字符就按"中文提问"处理
    private static final Pattern CHINESE = Pattern.compile("[\\u4e00-\\u9fa5]");

    public RagContextService(VectorStore vectorStore,
                             RerankService rerankService,
                             @Value("${rag.recall-top-k:10}") int recallTopK) {
        this.vectorStore = vectorStore;
        this.rerankService = rerankService;
        this.recallTopK = recallTopK;
    }

    // 返回可直接拼进 prompt 的参考资料；没有命中或失败时返回 null
    public String buildContext(String userMessage, String searchQuery) {
        String query = buildQuery(userMessage, searchQuery);
        if (!StringUtils.hasText(query)) {
            return null;
        }
        try {
            // 粗召回多取一些，交给 rerank 挑；topK 小的话 rerank 没得选
            List<Document> candidates = vectorStore.similaritySearch(
                    SearchRequest.builder().query(query).topK(recallTopK).build());
            if (candidates == null || candidates.isEmpty()) {
                return null;
            }
            List<Document> ranked = rerankService.rerank(query, candidates);
            List<Document> selected = selectByPriority(ranked);
            String context = formatContext(selected);
            if(!StringUtils.hasText(context)) {return null;}

            return "参考资料：\n" + "---\n" + context + "\n" +
                    "\n请优先依据以上资料回答；资料里没有的，明确说明不知道，不要编造。";
        } catch (Exception e) {
            log.warn("RAG 检索失败，跳过注入：{}", query, e);
            return null;
        }
    }

    // 检索词按语言分流：
    // · 中文提问 → 用原话。A/B 实测（8 题）：原话 top1 3/8，改写 3/8，混合 2/8——
    //   改写零收益，混合还会把"双相和抑郁有什么区别"的 top1 从双相挤成抑郁；
    // · 非中文提问 → 用改写词（模型已翻成中文）。原话是英文去打中文语料命中明显变差。
    private String buildQuery(String userMessage, String searchQuery) {
        String original = StringUtils.hasText(userMessage) ? userMessage.strip() : "";
        if (CHINESE.matcher(original).find()) {
            return StringUtils.truncate(original, 100);
        }
        return StringUtils.hasText(searchQuery) ? searchQuery : StringUtils.truncate(original, 100);
    }

    // 来源优先级：先取权威文档（WHO / 素养十条等），不够 TOP_N 才用问答语料补。
    // rerank 决定"组内排序"，这里决定"组间权重"——两个维度分开，互不干扰。
    // 包级可见：A/B 实验（RagAbTestRunner）要复用同一套规则，避免两份逻辑漂移
    List<Document> selectByPriority(List<Document> ranked) {
        List<Document> authoritative = new ArrayList<>();
        List<Document> fallback = new ArrayList<>();
        for (Document doc : ranked) {
            if (isQaCorpus(doc)) {
                fallback.add(doc);
            } else {
                authoritative.add(doc);
            }
        }
        List<Document> selected = new ArrayList<>(authoritative.subList(0, Math.min(TOP_N, authoritative.size())));
        for (Document doc : fallback) {
            if (selected.size() >= TOP_N) {
                break;
            }
            selected.add(doc);
        }
        return selected;
    }

    private boolean isQaCorpus(Document doc) {
        // id 形如 "psychology_data.txt#9"，前缀就是来源文件名
        return doc.getId() != null && doc.getId().startsWith(QA_SOURCE);
    }

    private String formatContext(List<Document> docs) {
        if(docs.isEmpty()) {return null;}
        List<String> pieces = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        int total = 0;
        for (Document doc : docs) {
            if(!seenIds.add(doc.getId())) {continue;}
            String raw = doc.getText();
            if(!StringUtils.hasText(raw)) {continue;}
            String text=raw.strip();
            text=truncate(text, MAX_CHUNK);
            if(total+text.length()>MAX_TOTAL) {break;}
            pieces.add(text);
            total += text.length();
        }
        if(pieces.isEmpty()) {return null;}
        return String.join("\n---\n", pieces);
    }
    private String truncate(String text, int maxLength) {
        if(text.length()<=maxLength) {return text;}
        int cut = -1;
        int limit = Math.min(maxLength, text.length()) - 1;
        for (int i = limit; i >= 0; i--) {
            if ("。！？；!?;".indexOf(text.charAt(i)) >= 0) { cut = i + 1; break; }
        }
        String head = cut > 0 ? text.substring(0, cut) : text.substring(0, maxLength);
        return head + "…";
    }
}
