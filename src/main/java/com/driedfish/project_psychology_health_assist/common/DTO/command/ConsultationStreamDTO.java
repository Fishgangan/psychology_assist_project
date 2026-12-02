package com.driedfish.project_psychology_health_assist.common.DTO.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ConsultationStreamDTO {
    @NotBlank(message = "会话ID不能为空")
    private String sessionId;
    @NotBlank(message = "用户消息不能为空")
    @Size(max=2000,message = "用户消息长度不能超过2000个字符")
    private String userMessage;

    // 重新生成：撤销上一轮（不重复存用户消息、删掉上一条 AI 回复与记忆尾条）再重新请求
    private boolean regenerate;
}
