package com.ssm.agriculturalsystem.service;

import com.ssm.agriculturalsystem.entity.SysUser;

import java.util.List;

/**
 * 用户业务接口。
 *
 * <p><strong>项目约定：Service 不负责输入合法性校验。</strong>
 * 判空、长度、角色白名单、旧密码比对、用户是否存在等，全部由 Controller 在调用前完成，
 * Service 只做「按参数执行」，这样约定贯穿全项目（Sensor 系列接口同理）。</p>
 *
 * <p>因此这里的写方法统一返回 <strong>影响行数</strong>：1 = 成功，0 = id 不存在。
 * 调用方（Controller）据此决定返回 {@code ResultCode.USER_NOT_FOUND} 还是成功。</p>
 */
public interface SysUserService {

    /**
     * 按 id 查询用户。
     *
     * @return 用户实体（含 BCrypt 哈希，序列化时被 {@code @JsonIgnore} 屏蔽）；不存在返回 {@code null}
     */
    SysUser getById(Long id);

    /**
     * 查询全部用户，按 id 升序。
     *
     * <p>不分页：当前数据量个位数，分页属过度设计，等上百条再补。</p>
     */
    List<SysUser> list();

    /**
     * 修改昵称（覆盖式，允许与旧值相同）。
     *
     * @return 影响行数，0 表示用户不存在
     */
    int updateNickname(Long id, String nickname);

    /** 统计某角色下已启用的人数（ADMIN 边界检查用）。 */
    long countEnabledByRole(String role);

    /**
     * 修改密码。
     *
     * <p>入参是<strong>明文新密码</strong>，由本方法用 {@code BCryptPasswordEncoder} 编码后落库；
     * 「旧密码是否正确」由 Controller 用 {@code PasswordEncoder.matches} 校验后再调用本方法。</p>
     *
     * @return 影响行数，0 表示用户不存在
     */
    int changePassword(Long id, String newPassword);

    /**
     * 启用 / 停用账号（停用 = {@code enabled=false}，不是删除记录）。
     *
     * @return 影响行数，0 表示用户不存在
     */
    int updateEnabled(Long id, Boolean enabled);

    /**
     * 修改角色。
     *
     * <p>角色是否在白名单内由 Controller 用 {@code RoleEnum.isValid} 校验，本方法不判断。</p>
     *
     * @return 影响行数，0 表示用户不存在
     */
    int updateRole(Long id, String role);
}
