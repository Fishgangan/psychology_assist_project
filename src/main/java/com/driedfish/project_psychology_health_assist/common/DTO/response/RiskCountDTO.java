package com.driedfish.project_psychology_health_assist.common.DTO.response;

// SQL 聚合结果：某个风险等级有多少会话
public record RiskCountDTO(String riskLevel, Long cnt) {
}
