package com.ssm.agriculturalsystem.service.impl;

import com.ssm.agriculturalsystem.common.security.JwtTokenService;
import com.ssm.agriculturalsystem.dto.LoginResponse;
import com.ssm.agriculturalsystem.entity.SysUser;
import com.ssm.agriculturalsystem.mapper.SysUserMapper;
import com.ssm.agriculturalsystem.service.AuthService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 登录实现。
 *
 * <p>三种失败（用户不存在 / 密码错 / 账号停用）对外都返回 null，Controller 统一提示
 * 「用户名或密码错误」——否则攻击者能靠提示差异判断账号是否存在。停用原因只在服务端日志里留痕。</p>
 */
@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

    @Autowired
    SysUserMapper sysUserMapper;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JwtTokenService jwtTokenService;

    @Override
    public LoginResponse login(String username, String rawPassword) {
        SysUser user = sysUserMapper.selectByUsername(username);
        if (user == null) {
            log.info("登录失败：用户不存在，username={}", username);
            return null;
        }
        if (!passwordEncoder.matches(rawPassword, user.getPassword())) {
            log.info("登录失败：密码错误，username={}", username);
            return null;
        }
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            log.warn("登录失败：账号已停用，username={}", username);
            return null;
        }

        String token = jwtTokenService.issue(user);
        log.info("登录成功：username={}，role={}，有效期 {} 分钟", username, user.getRole(), jwtTokenService.expireMinutes());
        return new LoginResponse(token, "Bearer", jwtTokenService.expireSeconds(), user);
    }
}
