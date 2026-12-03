package com.ssm.agriculturalsystem.mapper;

import com.ssm.agriculturalsystem.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户表 {@code sys_user} 的持久层。
 *
 * <p>所有 update 都返回影响行数：0 表示 id 不存在（Service 不预查，用它判断即可）。</p>
 */
@Mapper
public interface SysUserMapper {

    /** 按主键查，查不到返回 null。 */
    SysUser selectById(Long id);

    /** 按用户名查（登录用），查不到返回 null。 */
    SysUser selectByUsername(String username);

    /** 统计某角色下「已启用」的人数（用于「至少保留一个启用的管理员」这条边界）。 */
    long countEnabledByRole(@Param("role") String role);

    /** 全量列表，按 id 升序。 */
    List<SysUser> listAll();

    /** 改昵称；返回影响行数。 */
    int updateNickname(@Param("id") Long id, @Param("nickname") String nickname);

    /** 改密码（传入的必须是已编码的哈希）；返回影响行数。 */
    int updatePassword(@Param("id") Long id, @Param("password") String password);

    /** 启用/停用；返回影响行数。 */
    int updateEnabled(@Param("id") Long id, @Param("enabled") Boolean enabled);

    /** 改角色；返回影响行数。 */
    int updateRole(@Param("id") Long id, @Param("role") String role);
}
