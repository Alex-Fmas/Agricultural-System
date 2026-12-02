package com.ssm.agriculturalsystem.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改密码请求体。
 *
 * <p>密码走 body 而不是 query，避免出现在访问日志/URL 历史里。
 * 旧密码是否正确、新旧是否相同，由 Controller 用 {@code PasswordEncoder.matches} 判断。</p>
 */
public record ChangePasswordRequest(
        @NotBlank(message = "原密码不能为空")
        String oldPassword,

        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 32, message = "新密码长度需为 6~32 个字符")
        String newPassword) {
}
