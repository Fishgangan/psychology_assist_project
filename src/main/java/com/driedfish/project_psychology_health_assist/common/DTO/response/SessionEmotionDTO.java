package com.driedfish.project_psychology_health_assist.common.DTO.response;

import com.fasterxml.jackson.databind.JsonNode;

// 会话情绪总结：analysis 是原始 JSON，解析失败时为 null
public record SessionEmotionDTO(JsonNode analysis, Long updatedAt) {
}
