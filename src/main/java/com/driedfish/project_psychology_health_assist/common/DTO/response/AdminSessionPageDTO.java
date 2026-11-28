package com.driedfish.project_psychology_health_assist.common.DTO.response;

import java.util.List;

// 管理员分页查询会话
public record AdminSessionPageDTO(List<Item> records, long total, long pageNum, long pageSize) {

    // startedAt 用毫秒时间戳，和 StreamChatSessionItem 保持一致
    public record Item(Long id, Long userId, String username, String title, Long startedAt, Long messageCount) {
    }
}
