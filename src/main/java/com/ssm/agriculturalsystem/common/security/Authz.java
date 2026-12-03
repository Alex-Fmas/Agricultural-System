package com.ssm.agriculturalsystem.common.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 鉴权辅助 Bean，供 {@code @PreAuthorize} 的 SpEL 调用：{@code @authz.isSelf(#id)}。
 *
 * <p>名字 {@code authz} 是 Bean 名称，SpEL 里用的就是它；改名字会让所有注解失效（编译能过、运行报错），
 * 所以别改。</p>
 */
@Component("authz")
public class Authz {

    /** 当前登录用户；未登录（或测试里用字符串 principal）时返回 null。 */
    public LoginUser current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof LoginUser loginUser) {
            return loginUser;
        }
        return null;
    }

    /** 路径/请求体里的 id 是否就是当前登录用户。 */
    public boolean isSelf(Long id) {
        LoginUser user = current();
        return user != null && Objects.equals(user.id(), id);
    }

    /** 当前用户 id；未登录返回 null。 */
    public Long currentUserId() {
        LoginUser user = current();
        return user == null ? null : user.id();
    }

    /** 当前用户角色名（ADMIN/OPERATOR/USER）；未登录返回 null。 */
    public String currentRole() {
        LoginUser user = current();
        return user == null ? null : user.role();
    }
}
