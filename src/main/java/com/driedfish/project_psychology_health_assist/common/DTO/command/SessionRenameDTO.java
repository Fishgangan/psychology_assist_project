package com.driedfish.project_psychology_health_assist.common.DTO.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

// 会话重命名
@Data
public class SessionRenameDTO {
    @NotBlank(message = "会话标题不能为空")
    @Size(max = 200, message = "会话标题不能超过200个字符")
    private String title;
}
