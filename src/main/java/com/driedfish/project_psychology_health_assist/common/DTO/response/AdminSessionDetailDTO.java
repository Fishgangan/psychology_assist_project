package com.driedfish.project_psychology_health_assist.common.DTO.response;

import com.driedfish.project_psychology_health_assist.common.entity.ConsultationMessage;
import com.driedfish.project_psychology_health_assist.common.entity.ConsultationSession;

import java.util.List;

// 管理员查看会话详情（含消息分页）
public record AdminSessionDetailDTO(ConsultationSession session, List<ConsultationMessage> messages, long total) {
}
