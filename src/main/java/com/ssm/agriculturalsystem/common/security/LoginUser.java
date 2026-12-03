package com.ssm.agriculturalsystem.common.security;

/**
 * 登录用户（放进 SecurityContext 的 principal）。
 *
 * <p>带上 {@code id} 是为了让「本人或管理员」这类规则能判断是否本人
 * （见 {@code Authz#isSelf(Long)}）；{@code role} 同时会转成 {@code ROLE_xxx} 权限。</p>
 *
 * <p>字段都来自 JWT 的自定义 claim，服务端不查库，因此角色变更要等 token 过期才生效
 * （有效期 2 小时，见文档「无状态 JWT 的固有局限」）。</p>
 */
public record LoginUser(Long id, String username, String role) {
}
