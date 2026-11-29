package com.driedfish.project_psychology_health_assist.rag;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import redis.clients.jedis.JedisPooled;

// 会话级的「上一轮检索意图」：只存检索词，用来把追问串起来。
// 为什么不复用记忆摘要：摘要是一段叙述、缺关键词，拿去做向量检索命中很差。
// 覆盖即重置：用户换话题时模型给的是全新 searchQuery，写上去旧的就被顶掉了。
@Slf4j
@Component
@RequiredArgsConstructor
public class RagIntentStore {

    private static final String KEY_PREFIX = "rag_intent:";
    // 一天足够：换话题靠覆盖重置，TTL 只负责回收"不再回来"的会话
    private static final long TTL_SECONDS = 24 * 60 * 60;

    private final JedisPooled jedisPooled;

    public String get(String conversationId) {
        try {
            return jedisPooled.get(KEY_PREFIX + conversationId);
        } catch (Exception e) {
            // Redis 出问题不能拖垮检索：当作没有上文，本轮照常按原话查
            log.warn("读取检索意图失败：{}", conversationId, e);
            return null;
        }
    }

    public void save(String conversationId, String query) {
        if (!StringUtils.hasText(query)) {
            return;
        }
        try {
            jedisPooled.setex(KEY_PREFIX + conversationId, TTL_SECONDS, query);
        } catch (Exception e) {
            log.warn("保存检索意图失败：{}", conversationId, e);
        }
    }
}
