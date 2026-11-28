package com.driedfish.project_psychology_health_assist.common.DTO.response;

import java.util.List;

// 管理员分页查询用户
public record AdminUserPageDTO(List<UserDetailDTO> records, long total, long pageNum, long pageSize) {
}
