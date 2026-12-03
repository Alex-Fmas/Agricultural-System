package com.ssm.agriculturalsystem.controller;

import com.ssm.agriculturalsystem.common.Result;
import com.ssm.agriculturalsystem.common.enums.ResultCode;
import com.ssm.agriculturalsystem.common.enums.RoleEnum;
import com.ssm.agriculturalsystem.common.exception.BizException;
import com.ssm.agriculturalsystem.common.security.Authz;
import com.ssm.agriculturalsystem.dto.ChangePasswordRequest;
import com.ssm.agriculturalsystem.dto.UpdateEnabledRequest;
import com.ssm.agriculturalsystem.dto.UpdateNicknameRequest;
import com.ssm.agriculturalsystem.dto.UpdateRoleRequest;
import com.ssm.agriculturalsystem.entity.SysUser;
import com.ssm.agriculturalsystem.service.SysUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户接口。
 *
 * <p><strong>本类承担全部输入校验与权限判断</strong>（项目约定：Service 不校验）。</p>
 *
 * <p>授权规则：</p>
 * <ul>
 *   <li>列表 / 详情 / 启停 / 改角色：仅 ADMIN；</li>
 *   <li>改昵称 / 改密码：本人或 ADMIN；</li>
 *   <li>改密码时「本人」必须提供并校验旧密码，ADMIN 重置他人则不需要；</li>
 *   <li>边界：不能停用自己、不能改自己的角色，且系统至少保留一个启用的 ADMIN。</li>
 * </ul>
 *
 * <p>约定同其它控制器：成功看 body 的 {@code code}；业务失败（如用户不存在）HTTP 仍是 200，
 * 参数/权限类失败走异常通道，HTTP 对齐 400/403。</p>
 */
@RestController
@RequestMapping("/api/user")
public class SysUserController {

    @Autowired
    SysUserService sysUserService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    Authz authz;

    /** 全量用户列表（不返回密码）。 */
    @GetMapping("/list")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<List<SysUser>> list() {
        return Result.success(sysUserService.list());
    }

    /** 按 id 查用户；不存在返回 {@code USER_NOT_FOUND}。 */
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<SysUser> getById(@PathVariable @Positive(message = "id 必须为正整数") Long id) {
        SysUser user = sysUserService.getById(id);
        if (user == null) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        return Result.success(user);
    }

    /** 改昵称：本人或 ADMIN。 */
    @PutMapping("/{id}/nickname")
    @PreAuthorize("@authz.isSelf(#id) or hasRole('ADMIN')")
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
     * 改密码：本人或 ADMIN。
     *
     * <ul>
     *   <li>本人：必须提供旧密码且匹配，且新旧不能相同；</li>
     *   <li>ADMIN 改他人：不需要旧密码（管理员重置）。</li>
     * </ul>
     */
    @PutMapping("/{id}/password")
    @PreAuthorize("@authz.isSelf(#id) or hasRole('ADMIN')")
    public Result<Void> changePassword(
            @PathVariable @Positive(message = "id 必须为正整数") Long id,
            @Valid @RequestBody ChangePasswordRequest request) {

        SysUser target = sysUserService.getById(id);
        if (target == null) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }

        boolean self = authz.isSelf(id);
        if (self) {
            if (request.oldPassword() == null || request.oldPassword().isBlank()) {
                throw new BizException(ResultCode.PARAM_ERROR, "修改自己的密码必须提供原密码");
            }
            if (!passwordEncoder.matches(request.oldPassword(), target.getPassword())) {
                throw new BizException(ResultCode.PASSWORD_ERROR);
            }
            if (passwordEncoder.matches(request.newPassword(), target.getPassword())) {
                throw new BizException(ResultCode.PARAM_ERROR, "新密码不能与原密码相同");
            }
        }

        sysUserService.changePassword(id, request.newPassword());
        return Result.success(null, self ? "密码已修改" : "密码已重置");
    }

    /**
     * 启用 / 停用账号，仅 ADMIN。
     *
     * <p>两条边界：不能停用自己（否则把自己锁在门外）；不能停用最后一个启用的管理员。</p>
     */
    @PutMapping("/{id}/enabled")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> updateEnabled(
            @PathVariable @Positive(message = "id 必须为正整数") Long id,
            @Valid @RequestBody UpdateEnabledRequest request) {

        SysUser target = sysUserService.getById(id);
        if (target == null) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }

        if (Boolean.FALSE.equals(request.enabled())) {
            if (authz.isSelf(id)) {
                throw new BizException(ResultCode.FORBIDDEN, "不能停用当前登录账号");
            }
            if (RoleEnum.ADMIN.name().equals(target.getRole())
                    && sysUserService.countEnabledByRole(RoleEnum.ADMIN.name()) <= 1) {
                throw new BizException(ResultCode.FORBIDDEN, "系统至少需要保留一个启用的管理员");
            }
        }

        int rows = sysUserService.updateEnabled(id, request.enabled());
        if (rows == 0) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        return Result.success(null, Boolean.TRUE.equals(request.enabled()) ? "账号已启用" : "账号已停用");
    }

    /**
     * 改角色，仅 ADMIN。
     *
     * <p>不能改自己的角色（防止把自己降级后没人能恢复）；把最后一个启用的管理员改成别的角色同样拒绝。</p>
     */
    @PutMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> updateRole(
            @PathVariable @Positive(message = "id 必须为正整数") Long id,
            @Valid @RequestBody UpdateRoleRequest request) {

        if (!RoleEnum.isValid(request.role())) {
            throw new BizException(ResultCode.ROLE_INVALID);
        }

        SysUser target = sysUserService.getById(id);
        if (target == null) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }

        if (authz.isSelf(id)) {
            throw new BizException(ResultCode.FORBIDDEN, "不能修改自己的角色");
        }
        boolean wasEnabledAdmin = RoleEnum.ADMIN.name().equals(target.getRole())
                && Boolean.TRUE.equals(target.getEnabled());
        if (wasEnabledAdmin && !RoleEnum.ADMIN.name().equals(request.role())
                && sysUserService.countEnabledByRole(RoleEnum.ADMIN.name()) <= 1) {
            throw new BizException(ResultCode.FORBIDDEN, "系统至少需要保留一个启用的管理员");
        }

        int rows = sysUserService.updateRole(id, request.role());
        if (rows == 0) {
            return Result.error(ResultCode.USER_NOT_FOUND);
        }
        return Result.success(null, "角色已更新为 " + request.role());
    }
}
