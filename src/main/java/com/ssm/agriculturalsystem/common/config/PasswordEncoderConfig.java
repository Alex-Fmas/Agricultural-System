package com.ssm.agriculturalsystem.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码编码器配置。
 *
 * <p>只引入 {@code spring-security-crypto} 这个 jar，<strong>没有</strong>引入
 * {@code spring-boot-starter-security}，所以不会启用 Security 的过滤器链，现有接口行为不变。</p>
 */
@Configuration
public class PasswordEncoderConfig {

    /**
     * BCrypt 编码器（默认强度 10）。
     *
     * <p>同一个明文每次 {@code encode} 的结果都不同（自带随机 salt），所以校验只能用
     * {@code matches(raw, encoded)}，不能字符串比较，也不能把哈希当缓存 key。</p>
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
