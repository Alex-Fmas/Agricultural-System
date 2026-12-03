package com.ssm.agriculturalsystem.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * 解析 {@code Authorization: Bearer <token>} 并把用户放进 SecurityContext。
 *
 * <p>行为约定：</p>
 * <ul>
 *   <li>没有 Authorization 头 → 直接放行，交给 Security 决定是否需要登录（受保护接口会被 401）；</li>
 *   <li>token 无效/过期/被篡改 → 清空上下文 + 打标记，同样放行，最终由 {@link RestAuthenticationEntryPoint}
 *       返回统一信封的 401（而不是在过滤器里直接写响应，避免绕过 Security 的异常链）；</li>
 *   <li>放行的接口（如登录、探活）带坏 token 也不影响正常访问。</li>
 * </ul>
 *
 * <p>注意：这个类<strong>不加</strong> {@code @Component}。若声明成 Bean，Spring Boot 会把它
 * 再注册一次到 Servlet 容器，导致每个请求执行两遍。只在 {@code SecurityConfig} 里 new 出来用。</p>
 */
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** 坏 token 的原因，供 EntryPoint 生成提示。 */
    public static final String ERROR_ATTRIBUTE = "jwt.error";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenService tokenService;

    public JwtAuthenticationFilter(JwtTokenService tokenService) {
        this.tokenService = tokenService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            try {
                Jwt jwt = tokenService.parse(token);
                LoginUser user = new LoginUser(
                        Long.valueOf(jwt.getSubject()),
                        jwt.getClaimAsString("username"),
                        jwt.getClaimAsString("role"));

                List<SimpleGrantedAuthority> authorities =
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.role()));
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(user, null, authorities);
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (Exception e) {
                SecurityContextHolder.clearContext();
                request.setAttribute(ERROR_ATTRIBUTE, "token 无效或已过期");
                log.debug("JWT 解析失败：{}", e.getMessage());
            }
        }

        chain.doFilter(request, response);
    }
}
