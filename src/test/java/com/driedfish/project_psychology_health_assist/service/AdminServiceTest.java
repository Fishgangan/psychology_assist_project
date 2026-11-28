package com.driedfish.project_psychology_health_assist.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.driedfish.project_psychology_health_assist.common.DTO.response.AdminSessionPageDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.RiskCountDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.RiskStatsDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.StatsOverviewDTO;
import com.driedfish.project_psychology_health_assist.common.ResultCode;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationMessage;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationSession;
import com.driedfish.project_psychology_health_assist.common.entity.User;
import com.driedfish.project_psychology_health_assist.common.exception.BusinessException;
import com.driedfish.project_psychology_health_assist.enumClass.UserType;
import com.driedfish.project_psychology_health_assist.mapper.ConsultationMessageMapper;
import com.driedfish.project_psychology_health_assist.mapper.ConsultationSessionMapper;
import com.driedfish.project_psychology_health_assist.mapper.UserMapper;
import com.driedfish.project_psychology_health_assist.support.MyBatisPlusTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 单元测试：Mapper 全部用 mock 替身，不启动 Spring、不连数据库
@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private ConsultationSessionMapper consultationSessionMapper;
    @Mock
    private ConsultationMessageMapper consultationMessageMapper;

    private AdminService adminService;

    @BeforeAll
    static void initMybatisPlus() {
        MyBatisPlusTestSupport.initEntity(User.class, ConsultationSession.class, ConsultationMessage.class);
    }

    @BeforeEach
    void setUp() {
        adminService = new AdminService(userMapper, consultationSessionMapper, consultationMessageMapper);
    }

    private User user(Long id, Integer userType) {
        User user = new User();
        user.setId(id);
        user.setUserType(userType);
        user.setStatus(1);
        return user;
    }

    @Test
    @DisplayName("普通用户调用写操作：service 层第二道闸拦住")
    void updateUserStatus_非管理员_抛权限异常() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, UserType.USER.getCode()));

        BusinessException e = assertThrows(BusinessException.class,
                () -> adminService.updateUserStatus(2L, 0, 1L));

        assertEquals(ResultCode.USER_NOT_ADMIN.getCode(), e.getCode());
    }

    @Test
    @DisplayName("状态值不是 0/1：抛参数错误")
    void updateUserStatus_状态非法_抛参数错误() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, UserType.ADMIN.getCode()));

        BusinessException e = assertThrows(BusinessException.class,
                () -> adminService.updateUserStatus(2L, 5, 1L));

        assertEquals(ResultCode.PARAM_INVALID.getCode(), e.getCode());
    }

    @Test
    @DisplayName("目标用户不存在：抛用户不存在")
    void updateUserStatus_目标用户不存在() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, UserType.ADMIN.getCode()));
        when(userMapper.selectById(99L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class,
                () -> adminService.updateUserStatus(99L, 0, 1L));

        assertEquals(ResultCode.USER_NOT_EXIST.getCode(), e.getCode());
    }

    @Test
    @DisplayName("禁用用户：写库时只更新 id 和 status")
    void updateUserStatus_成功_写入禁用状态() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, UserType.ADMIN.getCode()));
        when(userMapper.selectById(2L)).thenReturn(user(2L, UserType.USER.getCode()));

        adminService.updateUserStatus(2L, 0, 1L);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateById(captor.capture());
        assertEquals(2L, captor.getValue().getId());
        assertEquals(0, captor.getValue().getStatus());
    }

    @Test
    @DisplayName("重置密码：返回 10 位明文，库里只存哈希")
    void resetPassword_返回明文且落库为哈希() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, UserType.ADMIN.getCode()));
        when(userMapper.selectById(2L)).thenReturn(user(2L, UserType.USER.getCode()));

        String raw = adminService.resetPassword(2L, 1L);

        assertEquals(10, raw.length());
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateById(captor.capture());
        String saved = captor.getValue().getPassword();
        assertNotEquals(raw, saved);
        assertTrue(new BCryptPasswordEncoder().matches(raw, saved));
    }

    @Test
    @DisplayName("分页参数越界：页号收敛到 1，页大小收敛到 100")
    @SuppressWarnings("unchecked")
    void pageUsers_越界参数被收敛() {
        Page<User> stub = new Page<>(1, 100);
        stub.setRecords(List.of());
        doReturn(stub).when(userMapper).selectPage(any(), any());

        adminService.pageUsers(0, 999, null, null);

        ArgumentCaptor<Page<User>> captor = ArgumentCaptor.forClass(Page.class);
        verify(userMapper).selectPage(captor.capture(), any());
        assertEquals(1L, captor.getValue().getCurrent());
        assertEquals(100L, captor.getValue().getSize());
    }

    @Test
    @DisplayName("会话列表为空：直接返回空结果，不触发批量统计")
    @SuppressWarnings("unchecked")
    void pageSessions_空结果不查消息数() {
        Page<ConsultationSession> stub = new Page<>(1, 10);
        stub.setRecords(List.of());
        doReturn(stub).when(consultationSessionMapper).selectPage(any(), any());

        AdminSessionPageDTO dto = adminService.pageSessions(1, 10, 5L, null);

        assertTrue(dto.records().isEmpty());
        assertEquals(0, dto.total());
    }

    @Test
    @DisplayName("风险看板：0/1/2 固定返回，未分析的会话单独计数")
    void riskStats_固定等级与未分析() {
        when(consultationSessionMapper.countByRiskLevel()).thenReturn(List.of(
                new RiskCountDTO("2", 2L),
                new RiskCountDTO("1", 6L),
                new RiskCountDTO(null, 1L)));
        // 全部会话 12 个，其中 9 个有分析结果 → 3 个未分析
        when(consultationSessionMapper.selectCount(isNull())).thenReturn(12L);

        RiskStatsDTO stats = adminService.riskStats();

        assertEquals(12, stats.total());
        assertEquals(0L, stats.riskLevels().get("0"));
        assertEquals(6L, stats.riskLevels().get("1"));
        assertEquals(2L, stats.riskLevels().get("2"));
        assertEquals(1L, stats.riskLevels().get("未知"));
        assertEquals(3L, stats.riskLevels().get("未分析"));
    }

    @Test
    @DisplayName("概览统计：AI 消息单独计数")
    void statsOverview_统计四类数量() {
        when(userMapper.selectCount(isNull())).thenReturn(7L);
        when(consultationSessionMapper.selectCount(isNull())).thenReturn(3L);
        when(consultationMessageMapper.selectCount(isNull())).thenReturn(20L);
        when(consultationMessageMapper.selectCount(notNull())).thenReturn(9L);

        StatsOverviewDTO stats = adminService.statsOverview();

        assertEquals(7, stats.userCount());
        assertEquals(3, stats.sessionCount());
        assertEquals(20, stats.messageCount());
        assertEquals(9, stats.aiMessageCount());
    }
}
