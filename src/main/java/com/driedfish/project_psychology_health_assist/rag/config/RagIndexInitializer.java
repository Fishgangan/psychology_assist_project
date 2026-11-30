package com.driedfish.project_psychology_health_assist.rag.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.search.FTCreateParams;
import redis.clients.jedis.search.FieldName;
import redis.clients.jedis.search.IndexDataType;
import redis.clients.jedis.search.schemafields.SchemaField;
import redis.clients.jedis.search.schemafields.TagField;
import redis.clients.jedis.search.schemafields.TextField;
import redis.clients.jedis.search.schemafields.VectorField;

import java.util.List;

// 启动时确保向量索引存在。
// 为什么自己做：RedisVectorStore.initializeSchema(true) 会先取 embeddingModel.dimensions()，
// 模型名不在 Spring AI 内置表里时要真调一次 embed，拿不到维度就生成非法 FT.CREATE（DIM 参数错位），
// 直接让整个应用起不来。这里把维度写成常量，检查+创建都在自己手里，失败也只告警不影响启动。
@Slf4j
@Component
public class RagIndexInitializer {

    // bge-m3 输出 1024 维
    private static final int EMBEDDING_DIMENSIONS = 1024;
    private static final String INDEX_NAME = "spring-ai-index";
    // 与 Spring AI RedisVectorStore 的默认 key 前缀保持一致
    private static final String KEY_PREFIX = "embedding:";

    private final JedisPooled jedis;

    public RagIndexInitializer(JedisPooled jedis) {
        this.jedis = jedis;
    }

    @PostConstruct
    public void ensureIndex() {
        try {
            if (jedis.ftList().contains(INDEX_NAME)) {
                log.info("向量索引已存在：{}", INDEX_NAME);
                return;
            }
            jedis.ftCreate(INDEX_NAME, FTCreateParams.createParams()
                            .on(IndexDataType.JSON)
                            .addPrefix(KEY_PREFIX),
                    buildSchema());
            log.info("向量索引已创建：{}（维度 {}，前缀 {}）", INDEX_NAME, EMBEDDING_DIMENSIONS, KEY_PREFIX);
        } catch (Exception e) {
            // 索引建不出来时降级为"不检索"，不能拖垮启动
            log.warn("向量索引检查/创建失败，本轮启动将退化为不检索：{}", e.getMessage());
        }
    }

    private List<SchemaField> buildSchema() {
        return List.of(
                TextField.of(FieldName.of("$.content")).as("content"),
                VectorField.builder()
                        .fieldName(FieldName.of("$.embedding"))
                        .as("embedding")
                        .algorithm(VectorField.VectorAlgorithm.HNSW)
                        .addAttribute("TYPE", "FLOAT32")
                        .addAttribute("DIM", EMBEDDING_DIMENSIONS)
                        .addAttribute("DISTANCE_METRIC", "COSINE")
                        .build(),
                TagField.of(FieldName.of("$.source")).as("source"),
                TextField.of(FieldName.of("$.title")).as("title"),
                TextField.of(FieldName.of("$.section")).as("section"));
    }
}
