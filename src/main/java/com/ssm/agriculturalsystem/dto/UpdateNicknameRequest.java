package com.ssm.agriculturalsystem.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改昵称请求体。
 *
 * <p>约束是「形状校验」，由 Controller 层的 {@code @Valid} 触发，失败返回 400；
 * Service 不再重复判断。</p>
 */
public record UpdateNicknameRequest(
        @NotBlank(message = "昵称不能为空")
        @Size(max = 50, message = "昵称长度不能超过 50 个字符")
        String nickname) {
}
