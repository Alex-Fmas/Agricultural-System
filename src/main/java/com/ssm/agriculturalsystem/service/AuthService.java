package com.ssm.agriculturalsystem.service;

import com.ssm.agriculturalsystem.dto.LoginResponse;

/**
 * 认证业务。
 *
 * <p>与其它 Service 一致：<strong>不校验输入</strong>（用户名/密码是否为空由 Controller 的
 * {@code @Valid} 负责），只负责「查用户 → 比对密码 → 判断启用状态 → 签发 token」。</p>
 */
public interface AuthService {

    /**
     * 登录。
     *
     * @return 成功返回 token 与用户信息；用户不存在、密码错误、账号停用统一返回 {@code null}
     *         （Controller 转成统一的 401 提示，避免通过错误信息枚举账号）
     */
    LoginResponse login(String username, String rawPassword);
}
