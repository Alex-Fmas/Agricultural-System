package com.ssm.agriculturalsystem.dto;

import com.ssm.agriculturalsystem.entity.SysUser;

/**
 * 登录响应。
 *
 * @param token             JWT
 * @param tokenType         固定 Bearer，前端拼 {@code Authorization: Bearer <token>}
 * @param expiresInSeconds  有效期（秒），前端可据此提前提醒重新登录
 * @param user              用户信息（{@code SysUser.password} 标了 @JsonIgnore，不会泄露）
 */
public record LoginResponse(String token, String tokenType, long expiresInSeconds, SysUser user) {
}
