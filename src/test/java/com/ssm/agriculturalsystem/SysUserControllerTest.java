package com.ssm.agriculturalsystem;

import com.ssm.agriculturalsystem.service.SysUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link com.ssm.agriculturalsystem.controller.SysUserController} 的接口测试（含鉴权）。
 *
 * <p>演示账号（sql/console_2.sql）：id=1 admin/ADMIN、id=2 operator/OPERATOR、id=3 user/USER。</p>
 *
 * <p>加鉴权后每个请求都要带身份，因此用 {@link TestAuth} 构造 principal：
 * 「本人」用 {@code TestAuth.user()}（id=3），管理操作走 {@code TestAuth.admin()}（id=1）。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SysUserControllerTest {

    private static final long DEMO_USER_ID = 3L;
    private static final String DEMO_USERNAME = "user";
    private static final String DEMO_PASSWORD = "user123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    SysUserService sysUserService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder builder) {
        return builder.with(TestAuth.admin());
    }

    @Test
    @DisplayName("列表：ADMIN 可见，返回账号且无 password 字段")
    void list_shouldReturnUsersWithoutPassword() throws Exception {
        mockMvc.perform(asAdmin(get("/api/user/list")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].username").value("admin"))
                .andExpect(jsonPath("$.data[0].password").doesNotExist());
    }

    @Test
    @DisplayName("列表：普通用户 → HTTP 403")
    void list_asUser_shouldBeForbidden() throws Exception {
        mockMvc.perform(get("/api/user/list").with(TestAuth.user()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("按 id 查：命中 200，不存在返回 code 404（HTTP 仍 200）")
    void getById_shouldReturnUserOrNotFoundCode() throws Exception {
        mockMvc.perform(asAdmin(get("/api/user/" + DEMO_USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.username").value(DEMO_USERNAME))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        mockMvc.perform(asAdmin(get("/api/user/999999")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("按 id 查：id 非正数 → HTTP 400")
    void getById_nonPositiveId_shouldBeBadRequest() throws Exception {
        mockMvc.perform(asAdmin(get("/api/user/0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @DisplayName("改昵称：本人可改自己的，落库成功")
    void updateNickname_self_shouldPersist() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/nickname")
                        .with(TestAuth.user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"接口改的昵称\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        assertEquals("接口改的昵称", sysUserService.getById(DEMO_USER_ID).getNickname());
    }

    @Test
    @DisplayName("改昵称：普通用户改别人 → 403；空白昵称 → 400")
    void updateNickname_othersOrBlank_shouldFail() throws Exception {
        mockMvc.perform(put("/api/user/1/nickname")
                        .with(TestAuth.user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"越权\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/nickname")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("昵称不能为空"));
    }

    @Test
    @DisplayName("改昵称：用户不存在 → code 404（管理员操作）")
    void updateNickname_missingUser_shouldReturnNotFoundCode() throws Exception {
        mockMvc.perform(put("/api/user/999999/nickname")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"x\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("改密码（本人）：旧密码错 → HTTP 400 原密码不正确，密码不变")
    void changePassword_wrongOldPassword_shouldFail() throws Exception {
        String before = sysUserService.getById(DEMO_USER_ID).getPassword();

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .with(TestAuth.user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrong-one\",\"newPassword\":\"newPass456\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("原密码不正确"));

        assertEquals(before, sysUserService.getById(DEMO_USER_ID).getPassword(), "失败时密码不应变更");
    }

    @Test
    @DisplayName("改密码（本人）：缺旧密码 → 400；新旧相同 → 400；新密码过短 → 400")
    void changePassword_self_shouldValidateOldPassword() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .with(TestAuth.user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"newPass456\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("修改自己的密码必须提供原密码"));

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .with(TestAuth.user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + DEMO_PASSWORD + "\",\"newPassword\":\"" + DEMO_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("新密码不能与原密码相同"));

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .with(TestAuth.user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + DEMO_PASSWORD + "\",\"newPassword\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("新密码长度需为 6~32 个字符"));
    }

    @Test
    @DisplayName("改密码（本人）：成功后新密码可校验、旧密码失效")
    void changePassword_self_success() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .with(TestAuth.user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + DEMO_PASSWORD + "\",\"newPassword\":\"newPass456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("密码已修改"));

        String stored = sysUserService.getById(DEMO_USER_ID).getPassword();
        assertTrue(passwordEncoder.matches("newPass456", stored));
        assertFalse(passwordEncoder.matches(DEMO_PASSWORD, stored));
    }

    @Test
    @DisplayName("改密码（管理员重置他人）：不需要旧密码")
    void changePassword_byAdmin_shouldNotRequireOldPassword() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"reset789\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("密码已重置"));

        assertTrue(passwordEncoder.matches("reset789", sysUserService.getById(DEMO_USER_ID).getPassword()));
    }

    @Test
    @DisplayName("启停：管理员停用他人 200；不能停用自己 403")
    void updateEnabled_boundaries() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/enabled")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("账号已停用"));
        assertFalse(sysUserService.getById(DEMO_USER_ID).getEnabled());

        // admin 停用自己（id=1）应被拦
        mockMvc.perform(put("/api/user/1/enabled")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("不能停用当前登录账号"));
    }

    @Test
    @DisplayName("改角色：管理员改他人 200；非法角色 400；改自己 403")
    void updateRole_rules() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/role")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        assertEquals("OPERATOR", sysUserService.getById(DEMO_USER_ID).getRole());

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/role")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"root\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("无效的角色"));

        mockMvc.perform(put("/api/user/1/role")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("不能修改自己的角色"));
    }

    @Test
    @DisplayName("最后一个启用的管理员不能被停用（token 里角色过期也算）")
    void updateEnabled_lastEnabledAdmin_shouldBeForbidden() throws Exception {
        // 构造：把 id=1 改成 USER（模拟 token 里仍是 ADMIN 的旧状态），此时 id=3 是唯一启用的管理员
        jdbcTemplate.update("UPDATE sys_user SET role = 'USER' WHERE id = 1");
        jdbcTemplate.update("UPDATE sys_user SET role = 'ADMIN' WHERE id = 3");

        mockMvc.perform(put("/api/user/3/enabled")
                        .with(TestAuth.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("系统至少需要保留一个启用的管理员"));
    }
}
