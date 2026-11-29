package com.driedfish.project_psychology_health_assist.rag.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.JedisPooled;
import org.springframework.ai.vectorstore.redis.RedisVectorStore.MetadataField;

// 向量库装配。检索不再用 QuestionAnswerAdvisor：
// 需要"改写后的查询词"和后续 rerank，改由 RagContextService 手动检索。
@Configuration
public class RagConfig {

    @Value("${spring.data.redis.host}")
    private String redisHost;

    @Value("${spring.data.redis.port}")
    private int redisPort;

    @Bean
    public JedisPooled jedisPooled() {
        return new JedisPooled(redisHost, redisPort);
    }

    @Bean
    public VectorStore vectorStore(JedisPooled jedisPooled, EmbeddingModel embeddingModel) {
        return RedisVectorStore.builder(jedisPooled, embeddingModel)
                // 定义元数据字段，用于存储文档的来源、标题和章节
                .metadataFields(
                        MetadataField.tag("source"),
                        MetadataField.text("title"),
                        MetadataField.text("section")
                )
                .initializeSchema(true)
                .build();
    }
}
