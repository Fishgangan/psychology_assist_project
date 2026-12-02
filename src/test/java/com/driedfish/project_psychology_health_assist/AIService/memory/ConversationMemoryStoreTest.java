package com.driedfish.project_psychology_health_assist.AIService.memory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 重新生成的回滚：尾部是 AI 就弹掉 AI，再弹掉它前面那条用户消息。
// 顺序错了会让同一句话在记忆里出现两次（prepare 还会再追加一次）。
class ConversationMemoryStoreTest {

    private StringRedisTemplate redisTemplate;
    private ListOperations<String, String> listOps;
    private ConversationMemoryStore store;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        listOps = mock(ListOperations.class);
        when(redisTemplate.opsForList()).thenReturn(listOps);
        store = new ConversationMemoryStore(redisTemplate);
    }

    @Test
    @DisplayName("尾部是 AI：弹两次（AI + 用户）")
    void 弹掉一整轮() {
        when(listOps.index(anyString(), org.mockito.ArgumentMatchers.eq(-1L)))
                .thenReturn("AI|回复", "USER|问题");

        store.removeLastTurn("c1");

        verify(listOps, times(2)).rightPop("chat_memory:c1");
    }

    @Test
    @DisplayName("尾部是用户消息：只弹一次")
    void 只有用户消息时弹一次() {
        when(listOps.index(anyString(), org.mockito.ArgumentMatchers.eq(-1L)))
                .thenReturn("USER|问题");

        store.removeLastTurn("c1");

        verify(listOps, times(1)).rightPop("chat_memory:c1");
    }

    @Test
    @DisplayName("空列表：不弹")
    void 空列表不弹() {
        when(listOps.index(anyString(), org.mockito.ArgumentMatchers.eq(-1L))).thenReturn(null);

        store.removeLastTurn("c1");

        verify(listOps, never()).rightPop(anyString());
    }

    @Test
    @DisplayName("摘要类条目不会被误弹成 AI")
    void 摘要条目不算AI() {
        when(listOps.index(anyString(), org.mockito.ArgumentMatchers.eq(-1L)))
                .thenReturn("SUMMARY|摘要");

        store.removeLastTurn("c1");

        // 摘要既不是 AI 也不是 USER：一次都不该弹
        verify(listOps, never()).rightPop(anyString());
    }
}
