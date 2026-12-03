package com.ssm.agriculturalsystem.common.security;

import com.ssm.agriculturalsystem.common.Result;
import com.ssm.agriculturalsystem.common.enums.ResultCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

/**
 * 未认证时的响应：401 + 统一 {@link Result} 信封。
 *
 * <p>必须自定义。Security 的异常发生在过滤器链，{@code @ControllerAdvice} 抓不到，
 * 默认会返回空 body 或 HTML，和项目「所有响应都是 Result」的约定冲突。</p>
 */
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        String reason = (String) request.getAttribute(JwtAuthenticationFilter.ERROR_ATTRIBUTE);
        Result<Void> body = reason == null
                ? Result.error(ResultCode.UNAUTHORIZED)
                : Result.error(ResultCode.UNAUTHORIZED, reason);

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
