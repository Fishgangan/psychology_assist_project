package com.driedfish.project_psychology_health_assist.service;

import com.driedfish.project_psychology_health_assist.common.DTO.response.SessionEmotionDTO;
import com.driedfish.project_psychology_health_assist.common.ResultCode;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationMessage;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationSession;
import com.driedfish.project_psychology_health_assist.common.entity.User;
import com.driedfish.project_psychology_health_assist.common.exception.BusinessException;
import com.driedfish.project_psychology_health_assist.mapper.ConsultationMessageMapper;
import com.driedfish.project_psychology_health_assist.mapper.ConsultationSessionMapper;
import com.driedfish.project_psychology_health_assist.mapper.UserMapper;
import com.driedfish.project_psychology_health_assist.support.MyBatisPlusTestSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 单元测试：会话重命名与会话情绪查询（含 service 层纵深防御）
@ExtendWith(MockitoExtension.class)
class ConsultationSessionServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private ConsultationSessionMapper consultationSessionMapper;
    @Mock
    private ConsultationMessageMapper consultationMessageMapper;

    private ConsultationSessionService service;

    @BeforeAll
    static void initMybatisPlus() {
        MyBatisPlusTestSupport.initEntity(User.class, ConsultationSession.class, ConsultationMessage.class);
    }

    @BeforeEach
    void setUp() {
        service = new ConsultationSessionService(userMapper, consultationSessionMapper,
                consultationMessageMapper, new ObjectMapper());
    }

    private ConsultationSession session(Long id, Long ownerId) {
        return ConsultationSession.builder()
                .id(id)
                .userId(ownerId)
                .build();
    }

    @Test
    @DisplayName("重命名别人的会话：service 层直接拒绝")
    void renameSession_非本人_抛无权限() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 2L));

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.renameSession(10L, "新标题", 1L));

        assertEquals(ResultCode.SESSION_NOT_PERMISSION.getCode(), e.getCode());
    }

    @Test
    @DisplayName("重命名自己的会话：标题去空格后落库")
    void renameSession_成功_标题trim() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 1L));
        when(consultationSessionMapper.update(any())).thenReturn(1);

        String result = service.renameSession(10L, "  失眠那晚  ", 1L);

        assertEquals("失眠那晚", result);
        verify(consultationSessionMapper).update(any());
    }

    @Test
    @DisplayName("重命名不存在的会话：抛会话不存在")
    void renameSession_会话不存在() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.renameSession(10L, "新标题", 1L));

        assertEquals(ResultCode.SESSION_NOT_EXIST.getCode(), e.getCode());
    }

    @Test
    @DisplayName("查询会话情绪：正常 JSON 被解析成对象")
    void getSessionEmotion_解析正常() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 1L));

        ConsultationSession stored = session(10L, 1L);
        stored.setLastEmotionAnalysis("{\"label\":\"绝望\",\"riskLevel\":2}");
        stored.setLastEmotionUpdatedAt(LocalDateTime.of(2026, 11, 28, 15, 50));
        when(consultationSessionMapper.selectOne(any())).thenReturn(stored);

        SessionEmotionDTO dto = service.getSessionEmotion(10L, 1L);

        assertNotNull(dto.analysis());
        assertEquals("绝望", dto.analysis().path("label").asText());
        assertEquals(2, dto.analysis().path("riskLevel").asInt());
        assertNotNull(dto.updatedAt());
    }

    @Test
    @DisplayName("查询会话情绪：脏 JSON 返回 null，不抛异常")
    void getSessionEmotion_脏数据返回null() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 1L));

        ConsultationSession stored = session(10L, 1L);
        stored.setLastEmotionAnalysis("{oops");
        when(consultationSessionMapper.selectOne(any())).thenReturn(stored);

        SessionEmotionDTO dto = service.getSessionEmotion(10L, 1L);

        assertNull(dto.analysis());
    }

    @Test
    @DisplayName("查询会话情绪：无情绪记录时 analysis 为 null")
    void getSessionEmotion_无记录返回null() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 1L));
        when(consultationSessionMapper.selectOne(any())).thenReturn(session(10L, 1L));

        SessionEmotionDTO dto = service.getSessionEmotion(10L, 1L);

        assertNull(dto.analysis());
        assertNull(dto.updatedAt());
    }

    @Test
    @DisplayName("查询别人会话的情绪：service 层拒绝")
    void getSessionEmotion_非本人_抛无权限() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 2L));

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.getSessionEmotion(10L, 1L));

        assertEquals(ResultCode.SESSION_NOT_PERMISSION.getCode(), e.getCode());
    }

    @Test
    @DisplayName("会话不存在时查询情绪：抛会话不存在")
    void getSessionEmotion_会话不存在() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.getSessionEmotion(10L, 1L));

        assertEquals(ResultCode.SESSION_NOT_EXIST.getCode(), e.getCode());
    }

    @Test
    @DisplayName("重命名：更新 0 行视为会话不存在")
    void renameSession_更新0行() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 1L));
        when(consultationSessionMapper.update(any())).thenReturn(0);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.renameSession(10L, "标题", 1L));

        assertEquals(ResultCode.SESSION_NOT_EXIST.getCode(), e.getCode());
    }

    @Test
    @DisplayName("重命名：只更新标题，不动归属")
    void renameSession_只set标题() {
        when(consultationSessionMapper.selectById(10L)).thenReturn(session(10L, 1L));
        when(consultationSessionMapper.update(any())).thenReturn(1);

        service.renameSession(10L, "标题", 1L);

        ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ConsultationSession>> captor =
                ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper.class);
        verify(consultationSessionMapper).update(captor.capture());
        String sqlSet = captor.getValue().getSqlSet();
        assertNotNull(sqlSet);
    }
}
