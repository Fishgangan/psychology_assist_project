package com.driedfish.project_psychology_health_assist.rag.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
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

    // 没有默认值，没配 REDIS_PASSWORD 启动就会失败——密码错一次的代价比启动失败大
    @Value("${spring.data.redis.password}")
    private String redisPassword;

    @Bean
    public JedisPooled jedisPooled() {
        // 加超时：云上连接可能被 NAT 掐成半开，没有超时会一直挂着等
        DefaultJedisClientConfig config = DefaultJedisClientConfig.builder()
                .password(redisPassword)
                .connectionTimeoutMillis(2000)
                .socketTimeoutMillis(2000)
                .build();
        return new JedisPooled(new HostAndPort(redisHost, redisPort), config);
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
                // 索引改为手动创建：Spring AI 建索引前要取 embeddingModel.dimensions()，
                // 模型名不在它内置表里时会真调一次 embed，拿不到维度就生成非法 FT.CREATE（DIM 参数错位），
                // 整个应用起不来。建索引命令见 docs/PROJECT_OUTLINE.md §11。
                .initializeSchema(false)
                .build();
    }
}
