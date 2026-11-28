package com.driedfish.project_psychology_health_assist.common.DTO.command;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

// 管理员修改用户状态
@Data
public class UserStatusCommandDTO {
    // 0 禁用 / 1 正常
    @NotNull(message = "状态不能为空")
    private Integer status;
}
