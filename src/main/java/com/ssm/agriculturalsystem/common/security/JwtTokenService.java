package com.ssm.agriculturalsystem.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.ssm.agriculturalsystem.entity.SysUser;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * JWT 签发与解析——全项目唯一接触密钥的地方。
 *
 * <p>算法固定 HS256（对称密钥）。Claims：{@code sub}=用户 id、{@code username}、
 * {@code role}、{@code iat}、{@code exp}、{@code iss}。解析时校验签名、过期时间与 issuer。</p>
 */
@Service
public class JwtTokenService {

    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_ROLE = "role";

    private final JwtProperties properties;
    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;

    public JwtTokenService(JwtProperties properties) {
        this.properties = properties;

        byte[] secretBytes = properties.secret() == null
                ? new byte[0]
                : properties.secret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            // 启动即失败，好过运行期签出弱密钥的 token
            throw new IllegalStateException("app.jwt.secret 至少需要 32 个字节（UTF-8），当前 " + secretBytes.length);
        }

        SecretKey key = new SecretKeySpec(secretBytes, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        // 校验 exp/nbf 之外，还要求 iss 匹配，防止别的系统用同一密钥签的 token 混进来
        this.decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
    }

    /** 为登录成功的用户签发 token。 */
    public String issue(SysUser user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(user.getId()))
                .issuedAt(now)
                .expiresAt(now.plus(properties.expireMinutes(), ChronoUnit.MINUTES))
                .claim(CLAIM_USERNAME, user.getUsername())
                .claim(CLAIM_ROLE, user.getRole())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /**
     * 解析并校验 token。
     *
     * @throws org.springframework.security.oauth2.jwt.JwtException 签名错误、过期、issuer 不符等
     */
    public Jwt parse(String token) {
        return decoder.decode(token);
    }

    /** 有效期（秒），给登录响应里的 expiresIn 用。 */
    public long expireSeconds() {
        return properties.expireMinutes() * 60;
    }

    public long expireMinutes() {
        return properties.expireMinutes();
    }
}
