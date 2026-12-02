package com.ssm.agriculturalsystem.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 启用 / 停用账号请求体。
 *
 * <p>用 {@code Boolean} 而不是 {@code boolean}：字段缺失时要能报「enabled 不能为空」，
 * 而不是静默当成 false 把账号停掉。</p>
 */
public record UpdateEnabledRequest(
        @NotNull(message = "enabled 不能为空")
        Boolean enabled) {
}
