package com.ssm.agriculturalsystem.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 配置（application.yaml 的 app.jwt）。
 *
 * @param secret        签名密钥，HS256 要求 UTF-8 字节数 ≥ 32；生产用环境变量注入，不要提交真实密钥
 * @param expireMinutes access token 有效期（分钟）
 * @param issuer        签发者，解析时会校验，避免拿别家签的 token 冒充
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, long expireMinutes, String issuer) {
}
