package com.driedfish.project_psychology_health_assist.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.driedfish.project_psychology_health_assist.common.DTO.response.AdminSessionDetailDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.AdminSessionPageDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.AdminUserPageDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.RiskCountDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.RiskStatsDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.SessionMessageCountDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.StatsOverviewDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.UserDetailDTO;
import com.driedfish.project_psychology_health_assist.common.ResultCode;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationMessage;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationSession;
import com.driedfish.project_psychology_health_assist.common.entity.User;
import com.driedfish.project_psychology_health_assist.common.exception.BusinessException;
import com.driedfish.project_psychology_health_assist.enumClass.UserType;
import com.driedfish.project_psychology_health_assist.mapper.ConsultationMessageMapper;
import com.driedfish.project_psychology_health_assist.mapper.ConsultationSessionMapper;
import com.driedfish.project_psychology_health_assist.mapper.UserMapper;
import com.driedfish.project_psychology_health_assist.service.convert.UserConvert;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// 管理后台：用户、会话、统计。越权由 @RequireAdmin 切面统一拦截
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    private static final int MAX_PAGE_SIZE = 100;
    // 去掉容易混淆的数字字母
    private static final String PASSWORD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";

    private final UserMapper userMapper;
    private final ConsultationSessionMapper consultationSessionMapper;
    private final ConsultationMessageMapper consultationMessageMapper;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    // 用户分页：keyword 同时匹配用户名 / 昵称 / 邮箱
    public AdminUserPageDTO pageUsers(int pageNum, int pageSize, String keyword, Integer status) {
        Page<User> page = new Page<>(normalizePageNum(pageNum), normalizePageSize(pageSize));
        LambdaQueryWrapper<User> queryWrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            queryWrapper.and(w -> w.like(User::getUsername, kw)
                    .or().like(User::getNickname, kw)
                    .or().like(User::getEmail, kw));
        }
        if (status != null) {
            queryWrapper.eq(User::getStatus, status);
        }
        // 同秒注册（如批量导入）时 created_at 并列，用 id 兜底保证分页稳定
        queryWrapper.orderByDesc(User::getCreatedAt)
                .orderByDesc(User::getId);
        Page<User> result = userMapper.selectPage(page, queryWrapper);
        List<UserDetailDTO> records = result.getRecords().stream()
                .map(UserConvert::entityToDetailResponse)
                .toList();
        return new AdminUserPageDTO(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public UserDetailDTO getUserDetail(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.USER_NOT_EXIST);
        }
        return UserConvert.entityToDetailResponse(user);
    }

    // 启用 / 禁用：只接受 0 或 1
    // 写操作在 service 层再校验一次管理员身份（纵深防御），读接口只靠切面
    public void updateUserStatus(Long userId, Integer status, Long adminUserId) {
        assertAdmin(adminUserId);
        // 不能禁用自己：管理员把自己禁掉后就没有入口恢复了（只有唯一管理员时尤其致命）
        if (userId.equals(adminUserId)) {
            throw new BusinessException(ResultCode.CANNOT_MODIFY_SELF);
        }
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException(ResultCode.PARAM_INVALID);
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.USER_NOT_EXIST);
        }
        User update = new User();
        update.setId(userId);
        update.setStatus(status);
        update.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(update);
    }

    // 重置密码：明文只返回这一次，库里只存哈希
    public String resetPassword(Long userId, Long adminUserId) {
        assertAdmin(adminUserId);
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.USER_NOT_EXIST);
        }
        String rawPassword = randomPassword(10);
        User update = new User();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(rawPassword));
        update.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(update);
        return rawPassword;
    }

    // service 层的管理员校验：防止新增入口漏标 @RequireAdmin 或内部直接调用
    private void assertAdmin(Long adminUserId) {
        User admin = userMapper.selectById(adminUserId);
        if (admin == null) {
            throw new BusinessException(ResultCode.USER_NOT_EXIST);
        }
        if (!UserType.ADMIN.getCode().equals(admin.getUserType())) {
            throw new BusinessException(ResultCode.USER_NOT_ADMIN);
        }
    }

    // 全部会话分页：可按用户、风险等级过滤；消息数批量查，避免 N+1
    public AdminSessionPageDTO pageSessions(int pageNum, int pageSize, Long userId, Integer riskLevel) {
        Page<ConsultationSession> page = new Page<>(normalizePageNum(pageNum), normalizePageSize(pageSize));
        LambdaQueryWrapper<ConsultationSession> queryWrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            queryWrapper.eq(ConsultationSession::getUserId, userId);
        }
        if (riskLevel != null) {
            if (riskLevel < 0) {
                // -1 表示"还没做过情绪分析"：筛选 JSON 为 NULL 的会话
                queryWrapper.isNull(ConsultationSession::getLastEmotionAnalysis);
            } else {
                // 风险等级存在 JSON 里，只能用 JSON_EXTRACT 过滤；{0} 是参数占位，不是拼接
                queryWrapper.apply("JSON_UNQUOTE(JSON_EXTRACT(last_emotion_analysis, '$.riskLevel')) = {0}",
                        String.valueOf(riskLevel));
            }
        }
        // 与会话列表一致：最近的在前，同秒用 id 兜底保证分页稳定
        queryWrapper.orderByDesc(ConsultationSession::getStartedAt)
                .orderByDesc(ConsultationSession::getId)
                .select(ConsultationSession::getId,
                        ConsultationSession::getUserId,
                        ConsultationSession::getSessionTitle,
                        ConsultationSession::getStartedAt);
        Page<ConsultationSession> result = consultationSessionMapper.selectPage(page, queryWrapper);
        List<ConsultationSession> sessions = result.getRecords();
        if (sessions.isEmpty()) {
            return new AdminSessionPageDTO(List.of(), 0, result.getCurrent(), result.getSize());
        }

        List<Long> sessionIds = sessions.stream().map(ConsultationSession::getId).toList();
        Map<Long, Long> countMap = consultationMessageMapper.getSessionMessageCounts(sessionIds).stream()
                .collect(Collectors.toMap(SessionMessageCountDTO::getSessionId,
                        SessionMessageCountDTO::getCnt,
                        (a, b) -> a));

        List<Long> userIds = sessions.stream().map(ConsultationSession::getUserId).distinct().toList();
        Map<Long, String> nameMap = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId,
                        u -> StringUtils.hasText(u.getNickname()) ? u.getNickname() : u.getUsername()));

        List<AdminSessionPageDTO.Item> items = sessions.stream()
                .map(session -> new AdminSessionPageDTO.Item(
                        session.getId(),
                        session.getUserId(),
                        nameMap.getOrDefault(session.getUserId(), "未知用户"),
                        session.getSessionTitle(),
                        session.getStartedAt() == null ? null
                                : session.getStartedAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                        countMap.getOrDefault(session.getId(), 0L)))
                .toList();
        return new AdminSessionPageDTO(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public AdminSessionDetailDTO getSessionDetail(Long sessionId, int pageNum, int pageSize) {
        ConsultationSession session = consultationSessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BusinessException(ResultCode.SESSION_NOT_EXIST);
        }
        Page<ConsultationMessage> page = new Page<>(normalizePageNum(pageNum), normalizePageSize(pageSize));
        Page<ConsultationMessage> result = consultationMessageMapper.selectPage(page,
                new LambdaQueryWrapper<ConsultationMessage>()
                        .eq(ConsultationMessage::getSessionId, sessionId)
                        .orderByAsc(ConsultationMessage::getId));
        return new AdminSessionDetailDTO(session, result.getRecords(), result.getTotal());
    }

    public StatsOverviewDTO statsOverview() {
        long userCount = userMapper.selectCount(null);
        long sessionCount = consultationSessionMapper.selectCount(null);
        long messageCount = consultationMessageMapper.selectCount(null);
        long aiMessageCount = consultationMessageMapper.selectCount(
                new LambdaQueryWrapper<ConsultationMessage>().eq(ConsultationMessage::getSenderType, 2));
        return new StatsOverviewDTO(userCount, sessionCount, messageCount, aiMessageCount);
    }

    // 风险看板：只统计等级分布（真正的运营指标），情绪标签属敏感数据，不做展示
    // 三个等级固定返回（没有就是 0），另外补上"未分析"，让所有会话都能对上账
    public RiskStatsDTO riskStats() {
        Map<String, Long> riskLevels = new LinkedHashMap<>();
        riskLevels.put("0", 0L);
        riskLevels.put("1", 0L);
        riskLevels.put("2", 0L);

        long analyzed = 0;
        for (RiskCountDTO row : consultationSessionMapper.countByRiskLevel()) {
            long count = row.cnt() == null ? 0L : row.cnt();
            // 脏 JSON 解析不出等级，归到"未知"
            riskLevels.merge(StringUtils.hasText(row.riskLevel()) ? row.riskLevel() : "未知", count, Long::sum);
            analyzed += count;
        }

        long total = consultationSessionMapper.selectCount(null);
        long unanalyzed = total - analyzed;
        if (unanalyzed > 0) {
            riskLevels.put("未分析", unanalyzed);
        }
        return new RiskStatsDTO(total, riskLevels);
    }

    private int normalizePageNum(int pageNum) {
        return Math.max(pageNum, 1);
    }

    private int normalizePageSize(int pageSize) {
        return Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
    }

    // SecureRandom 保证不可预测；字符集已去掉容易混淆的数字字母
    private String randomPassword(int length) {
        StringBuilder password = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            password.append(PASSWORD_CHARS.charAt(random.nextInt(PASSWORD_CHARS.length())));
        }
        return password.toString();
    }
}
