package com.ssm.agriculturalsystem.controller;

import com.ssm.agriculturalsystem.common.Result;
import com.ssm.agriculturalsystem.common.enums.ResultCode;
import com.ssm.agriculturalsystem.common.exception.BizException;
import com.ssm.agriculturalsystem.common.security.Authz;
import com.ssm.agriculturalsystem.common.security.LoginUser;
import com.ssm.agriculturalsystem.dto.LoginRequest;
import com.ssm.agriculturalsystem.dto.LoginResponse;
import com.ssm.agriculturalsystem.entity.SysUser;
import com.ssm.agriculturalsystem.service.AuthService;
import com.ssm.agriculturalsystem.service.SysUserService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

/**
 * 认证接口。
 *
 * <p>{@code /api/auth/login} 在 SecurityConfig 里放行；{@code /api/auth/me} 需要登录。</p>
 *
 * <p>没有 logout 接口：JWT 无状态，登出由客户端丢弃 token 完成。服务端不会让 token 立即失效，
 * 也就是说登出后 2 小时内该 token 仍可用——这是当前方案的已知取舍，见文档。</p>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    AuthService authService;

    @Autowired
    SysUserService sysUserService;

    @Autowired
    Authz authz;

    /**
     * 登录，返回 token。
     *
     * <p>失败统一 401「用户名或密码错误」，不区分「用户不存在 / 密码错 / 账号停用」。</p>
     */
    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request.username(), request.password());
        if (response == null) {
            throw new BizException(ResultCode.UNAUTHORIZED, "用户名或密码错误");
        }
        return Result.success(response, "登录成功");
    }

    /** 当前登录用户信息（前端刷新页面后用它恢复登录态）。 */
    @GetMapping("/me")
    public Result<SysUser> me() {
        LoginUser current = authz.current();
        if (current == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        SysUser user = sysUserService.getById(current.id());
        if (user == null) {
            // token 有效但用户已被删除：按未认证处理，前端会跳登录
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(user);
    }
}
