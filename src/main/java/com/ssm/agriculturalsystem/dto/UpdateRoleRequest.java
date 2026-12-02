package com.ssm.agriculturalsystem.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 修改角色请求体。
 *
 * <p>这里只校验「非空」；是否属于白名单由 Controller 用 {@code RoleEnum.isValid} 判断，
 * 因为白名单在枚举里，不该在 DTO 里复制一份。</p>
 */
public record UpdateRoleRequest(
        @NotBlank(message = "角色不能为空")
        String role) {
}
