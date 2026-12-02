package com.ssm.agriculturalsystem.common.enums;

import lombok.Getter;

/**
 * 用户角色白名单。
 *
 * <p>数据库 {@code sys_user.role} 是 varchar，存的是枚举的 {@code name()}（大写）。
 * 校验属于 Controller 的职责（Service 不校验输入），Controller 用 {@link #isValid(String)} 判断即可，
 * 免得写死字符串或大小写混用。</p>
 */
@Getter
public enum RoleEnum {

    ADMIN("管理员"),
    OPERATOR("操作员"),
    USER("普通用户");

    private final String label;

    RoleEnum(String label) {
        this.label = label;
    }

    /** 是否为合法角色名（区分大小写，必须是枚举 name）。 */
    public static boolean isValid(String role) {
        if (role == null) {
            return false;
        }
        for (RoleEnum value : values()) {
            if (value.name().equals(role)) {
                return true;
            }
        }
        return false;
    }
}
