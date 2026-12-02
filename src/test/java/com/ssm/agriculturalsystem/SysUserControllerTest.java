package com.ssm.agriculturalsystem;

import com.ssm.agriculturalsystem.service.SysUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link com.ssm.agriculturalsystem.controller.SysUserController} 的接口测试。
 *
 * <p>全部校验都在 Controller，所以这里按「HTTP 层行为」断言：
 * 参数/校验类失败 → HTTP 400；业务失败（用户不存在、旧密码错）→ HTTP 200 但 body.code 非 200。</p>
 *
 * <p>{@code @Transactional} 保证改动回滚，不会污染 sql/console_2.sql 的演示账号（id=3 的 user/user123）。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SysUserControllerTest {

    /** sql/console_2.sql 里的演示账号。 */
    private static final long DEMO_USER_ID = 3L;
    private static final String DEMO_USERNAME = "user";
    private static final String DEMO_PASSWORD = "user123";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    SysUserService sysUserService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("列表：200，返回三个演示账号，且没有 password 字段")
    void list_shouldReturnUsersWithoutPassword() throws Exception {
        mockMvc.perform(get("/api/user/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].username").value("admin"))
                .andExpect(jsonPath("$.data[0].password").doesNotExist());
    }

    @Test
    @DisplayName("按 id 查：命中 200，不存在返回 code 404（HTTP 仍 200）")
    void getById_shouldReturnUserOrNotFoundCode() throws Exception {
        mockMvc.perform(get("/api/user/" + DEMO_USER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.username").value(DEMO_USERNAME))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        mockMvc.perform(get("/api/user/999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("按 id 查：id 非正数 → HTTP 400")
    void getById_nonPositiveId_shouldBeBadRequest() throws Exception {
        mockMvc.perform(get("/api/user/0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @DisplayName("改昵称：正常 200 且落库；空白昵称 → 400")
    void updateNickname_shouldValidateAndPersist() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/nickname")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"接口改的昵称\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        assertTrue("接口改的昵称".equals(sysUserService.getById(DEMO_USER_ID).getNickname()));

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/nickname")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("昵称不能为空"));
    }

    @Test
    @DisplayName("改昵称：用户不存在 → code 404")
    void updateNickname_missingUser_shouldReturnNotFoundCode() throws Exception {
        mockMvc.perform(put("/api/user/999999/nickname")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"x\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("改密码：旧密码错 → code 400「原密码不正确」，密码不变")
    void changePassword_wrongOldPassword_shouldFail() throws Exception {
        String before = sysUserService.getById(DEMO_USER_ID).getPassword();

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrong-one\",\"newPassword\":\"newPass456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("原密码不正确"));

        assertTrue(before.equals(sysUserService.getById(DEMO_USER_ID).getPassword()), "失败时密码不应变更");
    }

    @Test
    @DisplayName("改密码：新旧相同 → code 400；新密码过短 → HTTP 400")
    void changePassword_sameAsOldOrTooShort_shouldFail() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + DEMO_PASSWORD + "\",\"newPassword\":\"" + DEMO_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("新密码不能与原密码相同"));

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + DEMO_PASSWORD + "\",\"newPassword\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("新密码长度需为 6~32 个字符"));
    }

    @Test
    @DisplayName("改密码：成功 → 200，新密码可校验通过、旧密码失效")
    void changePassword_success_shouldUpdateHash() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + DEMO_PASSWORD + "\",\"newPassword\":\"newPass456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("密码已修改"));

        String stored = sysUserService.getById(DEMO_USER_ID).getPassword();
        assertTrue(passwordEncoder.matches("newPass456", stored), "新密码应校验通过");
        assertFalse(passwordEncoder.matches(DEMO_PASSWORD, stored), "旧密码应失效");
    }

    @Test
    @DisplayName("启停：停用后 enabled=false；缺少字段 → HTTP 400")
    void updateEnabled_shouldToggleAndValidate() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/enabled")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("账号已停用"));

        assertFalse(sysUserService.getById(DEMO_USER_ID).getEnabled());

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/enabled")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("enabled 不能为空"));
    }

    @Test
    @DisplayName("改角色：白名单内 200；不在白名单 code 400 且不落库")
    void updateRole_shouldValidateWhitelist() throws Exception {
        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/role")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"OPERATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        assertTrue("OPERATOR".equals(sysUserService.getById(DEMO_USER_ID).getRole()));

        mockMvc.perform(put("/api/user/" + DEMO_USER_ID + "/role")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"root\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("无效的角色"));
        assertTrue("OPERATOR".equals(sysUserService.getById(DEMO_USER_ID).getRole()), "非法角色不应落库");
    }
}
