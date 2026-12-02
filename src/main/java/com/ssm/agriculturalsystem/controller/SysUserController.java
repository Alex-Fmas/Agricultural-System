package com.ssm.agriculturalsystem.controller;

import com.ssm.agriculturalsystem.common.Result;
import com.ssm.agriculturalsystem.common.enums.ResultCode;
import com.ssm.agriculturalsystem.common.enums.RoleEnum;
import com.ssm.agriculturalsystem.dto.ChangePasswordRequest;
import com.ssm.agriculturalsystem.dto.UpdateEnabledRequest;
import com.ssm.agriculturalsystem.dto.UpdateNicknameRequest;
import com.ssm.agriculturalsystem.dto.UpdateRoleRequest;
import com.ssm.agriculturalsystem.entity.SysUser;
import com.ssm.agriculturalsystem.service.SysUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户接口。
 *
 * <p><strong>本类承担全部输入校验</strong>（项目约定：Service 不校验）：
 * 路径 id 用 {@code @Positive}、请求体用 {@code @Valid} + record 约束、
 * 业务性判断（用户是否存在、旧密码是否正确、新旧密码是否相同、角色是否在白名单）都在方法体里完成。
 * Service 只按参数执行、返回影响行数。</p>
 *
 * <p>约定同 {@code SensorController}：成功看 body 的 {@code code}，
 * 业务失败（如用户不存在）HTTP 仍是 200，只有参数/校验类异常才对齐 400。</p>
 */
@RestController
@RequestMapping("/api/user")
public class SysUserController {

    @Autowired
    SysUserService sysUserService;

    @Autowired
    PasswordEncoder passwordEncoder;

    /** 全量用户列表（不返回密码，见 {@code SysUser#password} 的 @JsonIgnore）。 */
    @GetMapping("/list")
    public Result<List<SysUser>> list() {
        return Result.success(sysUserService.list());
    }

    /** 按 id 查用户；不存在返回 {@code USER_NOT_FOUND}。 */
    @GetMapping("/{id}")
    public Result<SysUser> getById(@PathVariable @Positive(message = "id 必须为正整数") Long id) {
        SysUser user = sysUserService.getById(id);
        if (user == null) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        return Result.success(user);
    }

    /** 改昵称。 */
    @PutMapping("/{id}/nickname")
    public Result<Void> updateNickname(
            @PathVariable @Positive(message = "id 必须为正整数") Long id,
            @Valid @RequestBody UpdateNicknameRequest request) {
        int rows = sysUserService.updateNickname(id, request.nickname());
        if (rows == 0) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        return Result.success(null, "昵称已更新");
    }

    /**
     * 改密码：先查用户 → 比对旧密码 → 拦「新旧相同」→ 交给 Service 编码落库。
     *
     * <p>三种失败分别是：用户不存在 404、旧密码错 400、新密码与旧密码相同 400。</p>
     */
    @PutMapping("/{id}/password")
    public Result<Void> changePassword(
            @PathVariable @Positive(message = "id 必须为正整数") Long id,
            @Valid @RequestBody ChangePasswordRequest request) {
        SysUser user = sysUserService.getById(id);
        if (user == null) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        if (!passwordEncoder.matches(request.oldPassword(), user.getPassword())) {
            return Result.error(ResultCode.PASSWORD_ERROR);
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            return Result.error(ResultCode.PARAM_ERROR, "新密码不能与原密码相同");
        }

        sysUserService.changePassword(id, request.newPassword());
        return Result.success(null, "密码已修改");
    }

    /** 启用 / 停用账号（停用 = enabled=false，不删除记录，也不清 Redis 缓存——用户数据本来不缓存）。 */
    @PutMapping("/{id}/enabled")
    public Result<Void> updateEnabled(
            @PathVariable @Positive(message = "id 必须为正整数") Long id,
            @Valid @RequestBody UpdateEnabledRequest request) {
        int rows = sysUserService.updateEnabled(id, request.enabled());
        if (rows == 0) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        return Result.success(null, Boolean.TRUE.equals(request.enabled()) ? "账号已启用" : "账号已停用");
    }

    /** 改角色；角色必须在 {@link RoleEnum} 白名单内。 */
    @PutMapping("/{id}/role")
    public Result<Void> updateRole(
            @PathVariable @Positive(message = "id 必须为正整数") Long id,
            @Valid @RequestBody UpdateRoleRequest request) {
        if (!RoleEnum.isValid(request.role())) {
            return Result.error(ResultCode.ROLE_INVALID);
        }
        int rows = sysUserService.updateRole(id, request.role());
        if (rows == 0) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        return Result.success(null, "角色已更新为 " + request.role());
    }
}
