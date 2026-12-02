package com.ssm.agriculturalsystem;

import com.ssm.agriculturalsystem.common.enums.RoleEnum;
import com.ssm.agriculturalsystem.entity.SysUser;
import com.ssm.agriculturalsystem.service.SysUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SysUserService} 的集成测试。
 *
 * <p>跑之前需要 MySQL 与 Redis 容器已启动（同 {@code ConnectionTest}）：
 * {@code docker compose up -d}。</p>
 *
 * <p>每个用例都标了 {@code @Transactional}，测试结束后自动回滚，
 * 不会污染 sql/console_2.sql 灌入的演示账号。</p>
 */
@SpringBootTest
@Transactional
class SysUserServiceTest {

    /** 用例专用的用户名，避免与演示账号冲突。 */
    private static final String TEST_USERNAME = "svc_test_user";

    @Autowired
    SysUserService sysUserService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    private Long userId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                "INSERT INTO sys_user (username, password, nickname, role, enabled) VALUES (?, ?, ?, ?, ?)",
                TEST_USERNAME, passwordEncoder.encode("init123"), "测试用户", "USER", true);
        userId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE username = ?", Long.class, TEST_USERNAME);
        assertNotNull(userId, "测试用户插入失败");
    }

    @Test
    @DisplayName("按 id 查询：命中返回实体，且 JSON 里没有 password")
    void getById_shouldReturnUser_andHidePasswordInJson() throws Exception {
        SysUser user = sysUserService.getById(userId);

        assertNotNull(user);
        assertEquals(TEST_USERNAME, user.getUsername());
        assertEquals("USER", user.getRole());
        assertTrue(user.getEnabled());
        assertNotNull(user.getCreateTime(), "create_time 应有数据库默认值");

        // 密码字段在 Java 侧可见（Controller 要比对），但序列化必须屏蔽
        assertNotNull(user.getPassword(), "Service 需要返回哈希供 Controller 比对");
        String json = objectMapper.writeValueAsString(user);
        assertFalse(json.contains("password"), "JSON 不应包含 password 字段，实际：" + json);
    }

    @Test
    @DisplayName("按 id 查询：不存在返回 null")
    void getById_missingId_shouldReturnNull() {
        assertNull(sysUserService.getById(999_999L));
    }

    @Test
    @DisplayName("列表：包含演示账号的三个角色，且按 id 升序")
    void list_shouldContainSeedUsers() {
        List<SysUser> users = sysUserService.list();

        assertFalse(users.isEmpty());
        Set<String> usernames = users.stream().map(SysUser::getUsername).collect(Collectors.toSet());
        assertTrue(usernames.containsAll(Set.of("admin", "operator", "user")),
                "应包含 sql/console_2.sql 灌入的演示账号，实际：" + usernames);

        Set<String> roles = users.stream().map(SysUser::getRole).collect(Collectors.toSet());
        assertTrue(roles.containsAll(Set.of("ADMIN", "OPERATOR", "USER")), "实际角色：" + roles);

        List<Long> ids = users.stream().map(SysUser::getId).collect(Collectors.toList());
        List<Long> sorted = ids.stream().sorted().collect(Collectors.toList());
        assertEquals(sorted, ids, "列表应按 id 升序");
    }

    @Test
    @DisplayName("改昵称：影响行数 1，重新查询已是新值")
    void updateNickname_shouldPersist() {
        int rows = sysUserService.updateNickname(userId, "改过的昵称");

        assertEquals(1, rows);
        assertEquals("改过的昵称", sysUserService.getById(userId).getNickname());
    }

    @Test
    @DisplayName("改密码：落库的是 BCrypt 哈希，且能用新密码校验通过")
    void changePassword_shouldStoreBcryptHash() {
        int rows = sysUserService.changePassword(userId, "newPass456");
        assertEquals(1, rows);

        String stored = sysUserService.getById(userId).getPassword();
        assertNotEquals("newPass456", stored, "不允许明文落库");
        assertTrue(stored.startsWith("$2"), "应为 BCrypt 哈希，实际：" + stored);
        assertTrue(passwordEncoder.matches("newPass456", stored), "新密码应校验通过");
        assertFalse(passwordEncoder.matches("init123", stored), "旧密码应失效");
    }

    @Test
    @DisplayName("停用 / 启用：enabled 正确翻转")
    void updateEnabled_shouldToggle() {
        assertEquals(1, sysUserService.updateEnabled(userId, false));
        assertFalse(sysUserService.getById(userId).getEnabled(), "应已停用");

        assertEquals(1, sysUserService.updateEnabled(userId, true));
        assertTrue(sysUserService.getById(userId).getEnabled(), "应已启用");
    }

    @Test
    @DisplayName("改角色：role 更新为 OPERATOR")
    void updateRole_shouldPersist() {
        assertEquals(1, sysUserService.updateRole(userId, RoleEnum.OPERATOR.name()));
        assertEquals("OPERATOR", sysUserService.getById(userId).getRole());
    }

    @Test
    @DisplayName("id 不存在：四个写方法都返回 0（Service 不预查，用影响行数表达）")
    void updates_missingId_shouldReturnZero() {
        long missing = 999_999L;

        assertEquals(0, sysUserService.updateNickname(missing, "x"));
        assertEquals(0, sysUserService.changePassword(missing, "x123456"));
        assertEquals(0, sysUserService.updateEnabled(missing, true));
        assertEquals(0, sysUserService.updateRole(missing, "USER"));
    }

    @Test
    @DisplayName("角色白名单：只认枚举 name，大小写与未知值都不合法")
    void roleEnum_shouldValidateWhitelist() {
        assertTrue(RoleEnum.isValid("ADMIN"));
        assertTrue(RoleEnum.isValid("OPERATOR"));
        assertTrue(RoleEnum.isValid("USER"));

        assertFalse(RoleEnum.isValid("admin"), "大小写必须严格匹配");
        assertFalse(RoleEnum.isValid("GUEST"), "未定义的角色不合法");
        assertFalse(RoleEnum.isValid(null));
        assertFalse(RoleEnum.isValid(""));
    }
}
