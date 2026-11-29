package com.driedfish.project_psychology_health_assist.rag;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import redis.clients.jedis.JedisPooled;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 检索意图存储：读、写、降级
@ExtendWith(MockitoExtension.class)
class RagIntentStoreTest {

    @Mock
    private JedisPooled jedisPooled;

    private RagIntentStore store;

    @BeforeEach
    void setUp() {
        store = new RagIntentStore(jedisPooled);
    }

    @Test
    @DisplayName("按会话 id 读取上一轮意图")
    void 读取意图() {
        when(jedisPooled.get("rag_intent:conversation_session_1")).thenReturn("失眠 缓解方法");

        assertEquals("失眠 缓解方法", store.get("conversation_session_1"));
    }

    @Test
    @DisplayName("保存时写入 1 天 TTL")
    void 保存带TTL() {
        store.save("conversation_session_1", "失眠 缓解方法");

        verify(jedisPooled).setex("rag_intent:conversation_session_1", 86400L, "失眠 缓解方法");
    }

    @Test
    @DisplayName("空检索词不写 Redis")
    void 空查询不写() {
        store.save("conversation_session_1", "   ");

        verifyNoInteractions(jedisPooled);
    }

    @Test
    @DisplayName("Redis 读取异常：返回 null，不抛给调用方")
    void 读取异常降级() {
        when(jedisPooled.get(anyString())).thenThrow(new RuntimeException("redis down"));

        assertNull(store.get("conversation_session_1"));
    }

    @Test
    @DisplayName("Redis 写入异常：吞掉，不影响本轮对话")
    void 写入异常降级() {
        doThrow(new RuntimeException("redis down")).when(jedisPooled)
                .setex(anyString(), anyLong(), anyString());

        assertDoesNotThrow(() -> store.save("conversation_session_1", "失眠"));
    }
}
