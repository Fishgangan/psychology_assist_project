package com.driedfish.project_psychology_health_assist.controller;

import com.driedfish.project_psychology_health_assist.annotation.RequireAdmin;
import com.driedfish.project_psychology_health_assist.common.DTO.command.UserStatusCommandDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.AdminSessionDetailDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.AdminSessionPageDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.AdminUserPageDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.RiskStatsDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.StatsOverviewDTO;
import com.driedfish.project_psychology_health_assist.common.DTO.response.UserDetailDTO;
import com.driedfish.project_psychology_health_assist.common.Result;
import com.driedfish.project_psychology_health_assist.service.AdminService;
import com.driedfish.project_psychology_health_assist.util.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

// 管理后台接口：每个方法都标 @RequireAdmin，切面按方法注解拦截
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    //用户分页列表
    @RequireAdmin
    @GetMapping("/users")
    public Result<AdminUserPageDTO> pageUsers(@RequestParam(defaultValue = "1") int pageNum,
                                              @RequestParam(defaultValue = "10") int pageSize,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) Integer status) {
        return Result.success(adminService.pageUsers(pageNum, pageSize, keyword, status));
    }

    //用户详情
    @RequireAdmin
    @GetMapping("/users/{id}")
    public Result<UserDetailDTO> getUser(@PathVariable Long id) {
        return Result.success(adminService.getUserDetail(id));
    }

    //禁用 / 启用用户
    @RequireAdmin
    @PutMapping("/users/{id}/status")
    public Result<String> updateUserStatus(@PathVariable Long id,
                                           @Valid @RequestBody UserStatusCommandDTO dto) {
        //当前管理员 id：service 层会用它再做一次身份校验
        Long adminUserId = SecurityUtils.getUserId();
        adminService.updateUserStatus(id, dto.getStatus(), adminUserId);
        return Result.success("用户状态已更新");
    }

    //重置密码：返回一次性明文
    @RequireAdmin
    @PostMapping("/users/{id}/reset-password")
    public Result<Map<String, String>> resetPassword(@PathVariable Long id) {
        Long adminUserId = SecurityUtils.getUserId();
        String password = adminService.resetPassword(id, adminUserId);
        return Result.success(Map.of("password", password, "tip", "该密码仅显示一次，请让用户登录后立即修改"));
    }

    //全部会话分页（可按用户、风险等级过滤）
    @RequireAdmin
    @GetMapping("/sessions")
    public Result<AdminSessionPageDTO> pageSessions(@RequestParam(defaultValue = "1") int pageNum,
                                                    @RequestParam(defaultValue = "10") int pageSize,
                                                    @RequestParam(required = false) Long userId,
                                                    @RequestParam(required = false) Integer riskLevel) {
        return Result.success(adminService.pageSessions(pageNum, pageSize, userId, riskLevel));
    }

    // 会话详情（含消息分页）
    // 暂停开放：管理员能看到任意用户完整对话，权限过重（见路线图 M13 权限收敛）。
    // 需要的场景应改为「用户举报 → 按需授权查看」，而不是后台随时可翻。
    // 恢复前请先补：审计日志 + 查看理由 + 最小范围（单会话/单时间段）。
    //
    // @RequireAdmin
    // @GetMapping("/sessions/{id}")
    // public Result<AdminSessionDetailDTO> getSessionDetail(@PathVariable Long id,
    //                                                       @RequestParam(defaultValue = "1") int pageNum,
    //                                                       @RequestParam(defaultValue = "10") int pageSize) {
    //     return Result.success(adminService.getSessionDetail(id, pageNum, pageSize));
    // }

    //概览统计
    @RequireAdmin
    @GetMapping("/stats/overview")
    public Result<StatsOverviewDTO> statsOverview() {
        return Result.success(adminService.statsOverview());
    }

    //风险看板：各风险等级的会话数
    @RequireAdmin
    @GetMapping("/stats/risk")
    public Result<RiskStatsDTO> riskStats() {
        return Result.success(adminService.riskStats());
    }
}
