package com.driedfish.project_psychology_health_assist.AIService;

import com.driedfish.project_psychology_health_assist.rag.RagGate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

// isCat 的长度守卫：模型判了"乱码"也要过这一关，短句/标点一律不算。
// 这条规则是踩过坑加的（模型把"？"判成乱码），必须锁住。
class TurnScreenServiceTest {

    private TurnScreenService service;

    @BeforeEach
    void setUp() {
        service = new TurnScreenService(mock(ChatClient.class), mock(RagGate.class), new ObjectMapper());
    }

    @Test
    @DisplayName("短输入：模型说是乱码也不算")
    void 短输入拒绝乱码() {
        assertFalse(service.allowCat("？", true));
        assertFalse(service.allowCat("在吗", true));
        assertFalse(service.allowCat("  嗯  ", true));
        assertFalse(service.allowCat("zcjjq", true));
    }

    @Test
    @DisplayName("够长的乱码：接受模型判断")
    void 长乱码接受() {
        assertTrue(service.allowCat("asdfghjklqwer", true));
        assertTrue(service.allowCat("恶风飞飞与和侧发放悲回风八二开发", true));
    }

    @Test
    @DisplayName("模型说不是乱码：无论多长都不算")
    void 模型否认即不算() {
        assertFalse(service.allowCat("asdfghjklqwer", false));
        assertFalse(service.allowCat("asdfghjklqwer", null));
    }

    @Test
    @DisplayName("空输入不炸")
    void 空输入安全() {
        assertFalse(service.allowCat("", true));
        assertFalse(service.allowCat(null, true));
    }
}
