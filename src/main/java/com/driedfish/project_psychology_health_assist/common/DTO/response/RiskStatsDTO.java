package com.driedfish.project_psychology_health_assist.common.DTO.response;

import java.util.Map;

// 风险看板：只统计等级分布，不暴露情绪标签（敏感数据）
public record RiskStatsDTO(long total, Map<String, Long> riskLevels) {
}
