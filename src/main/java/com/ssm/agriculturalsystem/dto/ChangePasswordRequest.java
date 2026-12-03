package com.ssm.agriculturalsystem.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改密码请求体。
 *
 * <p>密码走 body 而不是 query，避免出现在访问日志/URL 历史里。</p>
 *
 * <p>{@code oldPassword} <strong>不是必填</strong>：本人改自己必须给，管理员重置他人可省略。
 * 「何时必填」由 Controller 按「是否本人」判断，Service 不关心。</p>
 */
public record ChangePasswordRequest(
        @Size(max = 64, message = "原密码长度不合法")
        String oldPassword,

        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 32, message = "新密码长度需为 6~32 个字符")
        String newPassword) {
}
