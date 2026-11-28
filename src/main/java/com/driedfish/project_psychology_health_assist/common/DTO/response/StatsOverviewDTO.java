package com.driedfish.project_psychology_health_assist.common.DTO.response;

// 管理后台概览统计
public record StatsOverviewDTO(long userCount, long sessionCount, long messageCount, long aiMessageCount) {
}
