package com.ssm.agriculturalsystem.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统用户（表 {@code sys_user}）。
 *
 * <p>注意：{@link #password} 存的是 BCrypt 哈希（形如 {@code $2a$10$...}），
 * 并标了 {@link JsonIgnore}，任何 {@code Result.success(user)} 都不会把它序列化出去。
 * Controller 需要取它做旧密码比对时，直接调 getter 即可（注解只影响 JSON）。</p>
 */
@Data
public class SysUser {

    /** 主键 */
    private Long id;

    /** 登录名，唯一 */
    private String username;

    /** BCrypt 密码哈希，永不返回给客户端 */
    @JsonIgnore
    private String password;

    /** 昵称，可空 */
    private String nickname;

    /** 角色，取值见 {@code common/enums/RoleEnum}（ADMIN / OPERATOR / USER） */
    private String role;

    /** 是否启用：true 正常，false 已停用（不是删除） */
    private Boolean enabled;

    /** 创建时间，由数据库默认值填充 */
    private LocalDateTime createTime;
}
