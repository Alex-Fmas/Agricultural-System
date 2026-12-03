package com.ssm.agriculturalsystem;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 登录与 JWT 鉴权的接口测试。
 *
 * <p>覆盖：登录成功/失败/停用、无 token 401、带 token 放行、篡改 token 401、
 * 角色不足 403、{@code /auth/me}、探活接口匿名可访问。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthApiTest {

    private static final String LOGIN_URL = "/api/auth/login";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.data.token");
        assertNotNull(token);
        return token;
    }

    @Test
    @DisplayName("登录成功：返回 token、有效期与用户信息，且不含 password")
    void login_success() throws Exception {
        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresInSeconds").value(7200))
                .andExpect(jsonPath("$.data.user.username").value("admin"))
                .andExpect(jsonPath("$.data.user.role").value("ADMIN"))
                .andExpect(jsonPath("$.data.user.password").doesNotExist());
    }

    @Test
    @DisplayName("登录失败：密码错 / 用户不存在 都是 401 且提示一致（不暴露账号是否存在）")
    void login_fail_shouldNotLeakUserExistence() throws Exception {
        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"no-such-user\",\"password\":\"whatever\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    @DisplayName("登录失败：账号停用也是同一个 401 提示")
    void login_disabledUser_shouldFail() throws Exception {
        jdbcTemplate.update("UPDATE sys_user SET enabled = FALSE WHERE username = 'user'");

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"user\",\"password\":\"user123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    @DisplayName("登录参数为空 → HTTP 400")
    void login_blankInput_shouldBeBadRequest() throws Exception {
        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("无 token 访问受保护接口 → 401 + 统一信封")
    void protectedApi_withoutToken_shouldBeUnauthorized() throws Exception {
        mockMvc.perform(get("/api/sensor/list"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户未登录"));
    }

    @Test
    @DisplayName("带有效 token 访问受保护接口 → 200")
    void protectedApi_withToken_shouldPass() throws Exception {
        String token = login("admin", "admin123");

        mockMvc.perform(get("/api/sensor/list").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @DisplayName("篡改 token → 401 且提示 token 无效")
    void tamperedToken_shouldBeUnauthorized() throws Exception {
        String token = login("admin", "admin123");

        mockMvc.perform(get("/api/sensor/list").header("Authorization", "Bearer " + token + "x"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("token 无效或已过期"));
    }

    @Test
    @DisplayName("普通用户访问用户管理 → 403；访问传感器读接口 → 200")
    void roleBasedAccess() throws Exception {
        String token = login("user", "user123");

        mockMvc.perform(get("/api/user/list").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/sensor/list").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("普通用户上报数据 → 403（写接口要求 ADMIN/OPERATOR）")
    void report_asUser_shouldBeForbidden() throws Exception {
        String token = login("user", "user123");

        mockMvc.perform(post("/api/sensor")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":1,\"temperature\":20,\"humidity\":50,\"time\":\"2026-10-20T10:00:00\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("OPERATOR 可以上报")
    void report_asOperator_shouldPass() throws Exception {
        String token = login("operator", "operator123");

        mockMvc.perform(post("/api/sensor")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":1,\"temperature\":20,\"humidity\":50,\"time\":\"2026-10-21T10:00:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @DisplayName("/auth/me：返回当前登录用户")
    void me_shouldReturnCurrentUser() throws Exception {
        String token = login("admin", "admin123");

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    @DisplayName("探活接口匿名可访问")
    void hello_shouldBePublic() throws Exception {
        mockMvc.perform(get("/api/hello/sayHello"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("登出无接口：丢弃 token 前，服务端仍认为它有效（已知取舍）")
    void logout_isClientSideOnly() throws Exception {
        String token = login("admin", "admin123");

        // 没有 /api/auth/logout 路由：调用会落到兜底 500（已知的 404/405 问题）
        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().is5xxServerError());

        // 旧 token 仍能访问
        mockMvc.perform(get("/api/sensor/list").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        assertFalse(token.isEmpty());
    }
}
