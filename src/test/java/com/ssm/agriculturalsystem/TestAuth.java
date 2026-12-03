package com.ssm.agriculturalsystem;

import com.ssm.agriculturalsystem.common.security.LoginUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/**
 * 测试用的认证构造器。
 *
 * <p>直接用 {@code @WithMockUser} 时 principal 是字符串，拿不到用户 id，
 * 无法验证「本人或管理员」这类规则，所以这里塞一个 {@link LoginUser} 作为 principal。</p>
 */
final class TestAuth {

    private TestAuth() {
    }

    static RequestPostProcessor as(Long id, String username, String role) {
        LoginUser principal = new LoginUser(id, username, role);
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        return authentication(authentication);
    }

    /** 演示账号里的 admin（id=1）。 */
    static RequestPostProcessor admin() {
        return as(1L, "admin", "ADMIN");
    }

    /** 演示账号里的 user（id=3）。 */
    static RequestPostProcessor user() {
        return as(3L, "user", "USER");
    }

    static RequestPostProcessor operator(Long id) {
        return as(id, "operator", "OPERATOR");
    }
}
