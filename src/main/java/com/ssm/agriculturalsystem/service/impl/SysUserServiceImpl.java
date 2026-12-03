package com.ssm.agriculturalsystem.service.impl;

import com.ssm.agriculturalsystem.entity.SysUser;
import com.ssm.agriculturalsystem.mapper.SysUserMapper;
import com.ssm.agriculturalsystem.service.SysUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 用户业务实现。
 *
 * <p>无缓存：用户数据量小、会被频繁修改、且涉及权限，缓存收益低于一致性成本
 * （与 {@code SensorServiceImpl} 的只读监控数据性质不同）。</p>
 *
 * <p>不校验输入：见 {@link SysUserService} 的类注释。</p>
 */
@Slf4j
@Service
public class SysUserServiceImpl implements SysUserService {

    @Autowired
    SysUserMapper sysUserMapper;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Override
    public SysUser getById(Long id) {
        return sysUserMapper.selectById(id);
    }

    @Override
    public List<SysUser> list() {
        return sysUserMapper.listAll();
    }

    @Override
    public long countEnabledByRole(String role) {
        return sysUserMapper.countEnabledByRole(role);
    }

    @Override
    public int updateNickname(Long id, String nickname) {
        return sysUserMapper.updateNickname(id, nickname);
    }

    @Override
    public int changePassword(Long id, String newPassword) {
        // 编码是「存储格式」问题，不属于输入校验，放在 Service 内保证任何调用方写库的都是 BCrypt
        String encoded = passwordEncoder.encode(newPassword);
        int rows = sysUserMapper.updatePassword(id, encoded);
        log.debug("修改密码，id={}，影响行数={}", id, rows);
        return rows;
    }

    @Override
    public int updateEnabled(Long id, Boolean enabled) {
        return sysUserMapper.updateEnabled(id, enabled);
    }

    @Override
    public int updateRole(Long id, String role) {
        return sysUserMapper.updateRole(id, role);
    }
}
