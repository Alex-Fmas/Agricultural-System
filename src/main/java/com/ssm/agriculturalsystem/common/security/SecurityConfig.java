package com.ssm.agriculturalsystem.common.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 安全配置：无状态 JWT 鉴权。
 *
 * <p>授权分两层：</p>
 * <ol>
 *   <li>本类按「粗粒度路径」拦截（登录/探活/OPTIONS 放行；传感器写接口要求 ADMIN 或 OPERATOR；其余一律要登录）；</li>
 *   <li>细粒度规则（本人或管理员、仅管理员）用 {@code @PreAuthorize} 写在 Controller 方法上。</li>
 * </ol>
 *
 * <p>注意 {@code OPTIONS} 必须放行：浏览器预检不带 Authorization 头，被拦就表现为
 * 「CORS 报错」，而后端日志毫无异常——这是加 Security 后最常见的坑（见文档 §4.3 ①）。</p>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           JwtTokenService jwtTokenService,
                                           RestAuthenticationEntryPoint entryPoint,
                                           RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        // 过滤器在这里 new，不声明成 @Component：否则 Spring Boot 会把它再注册到 Servlet 容器，每个请求跑两遍
        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(jwtTokenService);

        http
                // 无 Cookie/Session，CSRF 无意义；CORS 由前端同源代理解决，不在这里开
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/auth/login", "/api/hello/**").permitAll()
                        // 读接口：任何已登录用户
                        .requestMatchers(HttpMethod.GET, "/api/sensor/**").authenticated()
                        // 写接口（上报、删除）：ADMIN / OPERATOR
                        .requestMatchers("/api/sensor/**").hasAnyRole("ADMIN", "OPERATOR")
                        // 其余全部要登录，细粒度规则在方法上
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
