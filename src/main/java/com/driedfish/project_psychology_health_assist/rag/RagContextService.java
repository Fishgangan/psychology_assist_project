package com.driedfish.project_psychology_health_assist.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;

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
    // 用 id 前缀判断而不是 metadata.source 兜底：
    // RedisVectorStore(1.0.3) 早期版本检索只回 distance / vector_score，自定义 metadata 会丢
    private static final String QA_SOURCE = "psychology_data.txt";

    public RagContextService(VectorStore vectorStore,
                             RerankService rerankService,
                             @Value("${rag.recall-top-k:10}") int recallTopK) {
        this.vectorStore = vectorStore;
        this.rerankService = rerankService;
        this.recallTopK = recallTopK;
    }
    // 检索结果：context 拼进 prompt；sources 用于前端引用溯源（M7）
    public record RagResult(String context, List<SourceRef> sources) {
    }

    // 一条出处：标题 + 来源文件 + 章节，足够用户核对，不暴露 chunk 全文
    public record SourceRef(String title, String source, String section) {
    }

    // 返回可直接拼进 prompt 的参考资料；没有命中或失败时返回 null
    public RagResult buildContext(String userMessage, String searchQuery) {
        String query = buildQuery(userMessage, searchQuery);
        if (!StringUtils.hasText(query)) {
            return null;
        }
        try {
            // 粗召回多取一些，交给 rerank 挑；topK 小的话 rerank 没得选
            List<Document> candidates = searchWithRetry(query);
            if (candidates == null || candidates.isEmpty()) {
                return null;
            }
            List<Document> ranked = rerankService.rerank(query, candidates);
            List<Document> selected = selectByPriority(ranked);
            String context = formatContext(selected);
            if(!StringUtils.hasText(context)) {
                return null;
            }

            String prompt = "<retrieved_context>\n" + context + "\n</retrieved_context>\n\n" +
                    "上文是背景信息，只用来帮你组织回答：\n" +
                    "1. 用你自己的话讲，禁止逐字复述，禁止贴出编号或标题；\n" +
                    "2. 禁止向用户提及参考、资料、检索、文档、材料这类词，把这些内容当作你本来就懂的常识；\n" +
                    "3. 信息不够就直说你了解得有限，不要补全、不要猜测。";
            List<SourceRef> sources = new ArrayList<>();
            for (Document doc : selected) {
                String source = Objects.toString(doc.getMetadata().get("source"), sourceFromId(doc.getId()));
                String title = Objects.toString(doc.getMetadata().get("title"), source);
                String section = Objects.toString(doc.getMetadata().get("section"), "");
                sources.add(new SourceRef(title, source, section));
            }
            return new RagResult(prompt, sources);
        } catch (Exception e) {
            log.warn("RAG 检索失败，跳过注入：{}", query, e);
            return null;
        }
    }

    // 检索词优先用模型给的 searchQuery：它已结合上下文解析过，
    // 「然后呢」这种零信息的追问也能变成「失眠缓解步骤」；
    // 只有模型没给词时才退回原话。needContext 只负责门控，不参与这里的选择。
    private String buildQuery(String userMessage, String searchQuery) {
        if (StringUtils.hasText(searchQuery)) {
            return searchQuery;
        }
        return StringUtils.hasText(userMessage) ? StringUtils.truncate(userMessage.strip(), 100) : "";
    }

    // 云上连接可能被 NAT 掐成半开，第一次调用会 Connection reset；此时池里那条坏连接已被丢弃，
    // 重试一次通常就能拿到新连接——比整轮降级成"不注入"划算
    private List<Document> searchWithRetry(String query) {
        try {
            return vectorStore.similaritySearch(
                    SearchRequest.builder().query(query).topK(recallTopK).build());
        } catch (Exception e) {
            log.warn("向量检索失败，重试一次：{}", e.getMessage());
            return vectorStore.similaritySearch(
                    SearchRequest.builder().query(query).topK(recallTopK).build());
        }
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
        // 检查文档来源是否为问答语料
        Object source = doc.getMetadata().get("source");
        // 如果 source 字段为空，尝试使用 id 字段
        String name=source!=null?String.valueOf(source):doc.getId();
        return name != null && name.startsWith(QA_SOURCE);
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
    private String sourceFromId(String id) {
        if (!StringUtils.hasText(id)) {
            return "";
        }
        int index = id.indexOf('#');
        return index > 0 ? id.substring(0, index) : id;
    }
}
