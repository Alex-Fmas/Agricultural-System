package com.ssm.agriculturalsystem;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 传感器写接口 / 查询接口的集成测试。
 *
 * <p>时间统一用 2026-10-xx（种子数据是 2026-11-10），避免互相干扰；
 * 类上 {@code @Transactional} 让全部改动回滚，Redis 的缓存 key 在每个用例前手工清一次。</p>
 *
 * <p>验证重点：</p>
 * <ul>
 *   <li>上报幂等：同一 {@code houseId + time} 重复上报只留一行、值被覆盖、返回成功；</li>
 *   <li>批量事务：任一条非法则整批不落库；</li>
 *   <li>查询：分页、跨度上限、latest 按时间、曲线聚合、极值；</li>
 *   <li>缓存：写操作后受影响的 key 被清掉。</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SensorApiTest {

    private static final String SENSOR_LIST_KEY = "greenhouse:sensor:list";
    private static final String HOUSE_KEY_PREFIX = "greenhouse:sensor:house:";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    /** 统一给所有 MockMvc 请求加上 ADMIN 身份（传感器接口不区分具体用户，只要能写即可）。 */
    @TestConfiguration(proxyBeanMethods = false)
    static class AuthDefaults {
        @Bean
        MockMvcBuilderCustomizer adminByDefault() {
            return builder -> builder.defaultRequest(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/")
                    .with(TestAuth.admin()));
        }
    }

    @BeforeEach
    void clearCache() {
        redisTemplate.delete(List.of(SENSOR_LIST_KEY,
                HOUSE_KEY_PREFIX + 1, HOUSE_KEY_PREFIX + 1 + ":latest",
                HOUSE_KEY_PREFIX + 7, HOUSE_KEY_PREFIX + 7 + ":latest"));
    }

    // ==================== 上报 ====================

    @Test
    @DisplayName("单条上报：返回 id 并落库")
    void report_shouldPersist() throws Exception {
        mockMvc.perform(post("/api/sensor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":1,\"temperature\":23.4,\"humidity\":55.5,\"time\":\"2026-10-01T08:00:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isNumber());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sensor WHERE house_id = 1 AND `time` = '2026-10-01 08:00:00'",
                Integer.class);
        assertEquals(1, count);
    }

    @Test
    @DisplayName("重复上报：同 houseId + time 只留一行，值被覆盖，且仍返回成功")
    void report_sameTime_shouldUpsert() throws Exception {
        String url = "/api/sensor";
        String first = "{\"houseId\":7,\"temperature\":20.0,\"humidity\":50.0,\"time\":\"2026-10-02T09:00:00\"}";
        String second = "{\"houseId\":7,\"temperature\":28.8,\"humidity\":58.8,\"time\":\"2026-10-02T09:00:00\"}";

        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(first))
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(second))
                .andExpect(jsonPath("$.code").value(200));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sensor WHERE house_id = 7 AND `time` = '2026-10-02 09:00:00'",
                Integer.class);
        assertEquals(1, count, "同一 houseId + time 只能有一行");

        Double temp = jdbcTemplate.queryForObject(
                "SELECT temperature FROM sensor WHERE house_id = 7 AND `time` = '2026-10-02 09:00:00'",
                Double.class);
        assertEquals(28.8, temp, 0.001, "重复上报应覆盖为新值");
    }

    @Test
    @DisplayName("单条上报：未来时间 → HTTP 400")
    void report_futureTime_shouldBeBadRequest() throws Exception {
        mockMvc.perform(post("/api/sensor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":1,\"temperature\":20,\"humidity\":50,\"time\":\"2030-01-01T00:00:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("采集时间不能晚于当前时间"));
    }

    @Test
    @DisplayName("单条上报：温度越界 / 缺字段 → HTTP 400")
    void report_invalidPayload_shouldBeBadRequest() throws Exception {
        mockMvc.perform(post("/api/sensor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":1,\"temperature\":99,\"humidity\":50,\"time\":\"2026-10-03T00:00:00\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/sensor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":1,\"humidity\":50,\"time\":\"2026-10-03T00:00:00\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("批量上报：3 条全部落库")
    void reportBatch_shouldPersistAll() throws Exception {
        String body = "[" +
                "{\"houseId\":1,\"temperature\":10.1,\"humidity\":40.1,\"time\":\"2026-10-04T10:00:00\"}," +
                "{\"houseId\":1,\"temperature\":11.1,\"humidity\":41.1,\"time\":\"2026-10-04T11:00:00\"}," +
                "{\"houseId\":7,\"temperature\":12.1,\"humidity\":42.1,\"time\":\"2026-10-04T12:00:00\"}]";

        mockMvc.perform(post("/api/sensor/batch").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(3));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sensor WHERE `time` >= '2026-10-04 10:00:00' AND `time` <= '2026-10-04 12:00:00'",
                Integer.class);
        assertEquals(3, count);
    }

    @Test
    @DisplayName("批量上报：任一条非法则整批不落库")
    void reportBatch_anyInvalid_shouldRollbackAll() throws Exception {
        String body = "[" +
                "{\"houseId\":1,\"temperature\":10.1,\"humidity\":40.1,\"time\":\"2026-10-05T10:00:00\"}," +
                "{\"houseId\":1,\"temperature\":10.1,\"humidity\":40.1,\"time\":\"2030-01-01T00:00:00\"}]";

        mockMvc.perform(post("/api/sensor/batch").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("第 2 条：采集时间不能晚于当前时间"));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sensor WHERE `time` = '2026-10-05 10:00:00'", Integer.class);
        assertEquals(0, count, "第 1 条也不应落库");
    }

    @Test
    @DisplayName("批量上报：超过 500 条 → HTTP 400")
    void reportBatch_overLimit_shouldBeBadRequest() throws Exception {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < 501; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"houseId\":1,\"temperature\":20,\"humidity\":50,\"time\":\"2026-10-06T00:00:00\"}");
        }
        sb.append(']');

        mockMvc.perform(post("/api/sensor/batch").contentType(MediaType.APPLICATION_JSON).content(sb.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("单次上报需在 1~500 条之间"));
    }

    // ==================== 查询 ====================

    @Test
    @DisplayName("时间段分页：total 与当前页条数正确，跨度超限 400")
    void range_shouldPageAndLimitSpan() throws Exception {
        String body = "[" +
                "{\"houseId\":1,\"temperature\":1.0,\"humidity\":10.0,\"time\":\"2026-10-07T01:00:00\"}," +
                "{\"houseId\":1,\"temperature\":2.0,\"humidity\":20.0,\"time\":\"2026-10-07T02:00:00\"}," +
                "{\"houseId\":1,\"temperature\":3.0,\"humidity\":30.0,\"time\":\"2026-10-07T03:00:00\"}]";
        mockMvc.perform(post("/api/sensor/batch").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/sensor/range")
                        .param("houseId", "1")
                        .param("from", "2026-10-07T00:00:00")
                        .param("to", "2026-10-08T00:00:00")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.list.length()").value(2));

        mockMvc.perform(get("/api/sensor/range")
                        .param("houseId", "1")
                        .param("from", "2026-10-01T00:00:00")
                        .param("to", "2026-10-20T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("查询跨度不能超过 7 天"));
    }

    @Test
    @DisplayName("latest：取采集时间最新的一条，不按 id")
    void latest_shouldUseMaxTime() throws Exception {
        // 先插一条较早的记录，再插一条较晚的；后插的 id 更大，但 latest 必须按 time
        mockMvc.perform(post("/api/sensor").contentType(MediaType.APPLICATION_JSON)
                .content("{\"houseId\":7,\"temperature\":5.0,\"humidity\":50,\"time\":\"2026-10-09T23:00:00\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/sensor/latest/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.time").value("2026-10-09T23:00:00"));
    }

    @Test
    @DisplayName("latest：没有数据 → code 404")
    void latest_emptyHouse_shouldReturnNotFoundCode() throws Exception {
        mockMvc.perform(get("/api/sensor/latest/999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("曲线：HOUR 按小时聚合、DAY 按天聚合，值正确")
    void curve_shouldAggregateByGranularity() throws Exception {
        String body = "[" +
                "{\"houseId\":7,\"temperature\":10.0,\"humidity\":40.0,\"time\":\"2026-10-10T01:10:00\"}," +
                "{\"houseId\":7,\"temperature\":20.0,\"humidity\":60.0,\"time\":\"2026-10-10T01:50:00\"}," +
                "{\"houseId\":7,\"temperature\":30.0,\"humidity\":80.0,\"time\":\"2026-10-10T02:10:00\"}]";
        mockMvc.perform(post("/api/sensor/batch").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/sensor/curve")
                        .param("houseId", "7")
                        .param("from", "2026-10-10T00:00:00")
                        .param("to", "2026-10-11T00:00:00")
                        .param("granularity", "HOUR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].bucket").value("2026-10-10 01:00:00"))
                .andExpect(jsonPath("$.data[0].sampleCount").value(2))
                .andExpect(jsonPath("$.data[0].avgTemperature").value(15.0))
                .andExpect(jsonPath("$.data[0].maxTemperature").value(20.0))
                .andExpect(jsonPath("$.data[0].minTemperature").value(10.0));

        mockMvc.perform(get("/api/sensor/curve")
                        .param("houseId", "7")
                        .param("from", "2026-10-10T00:00:00")
                        .param("to", "2026-10-11T00:00:00")
                        .param("granularity", "day"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].bucket").value("2026-10-10"))
                .andExpect(jsonPath("$.data[0].sampleCount").value(3));
    }

    @Test
    @DisplayName("极值：返回最大/最小温湿度，且不带发生时间字段")
    void extremes_shouldReturnMinMax() throws Exception {
        String body = "[" +
                "{\"houseId\":7,\"temperature\":10.0,\"humidity\":40.0,\"time\":\"2026-10-11T01:00:00\"}," +
                "{\"houseId\":7,\"temperature\":30.0,\"humidity\":80.0,\"time\":\"2026-10-11T02:00:00\"}]";
        mockMvc.perform(post("/api/sensor/batch").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/sensor/extremes")
                        .param("houseId", "7")
                        .param("from", "2026-10-11T00:00:00")
                        .param("to", "2026-10-12T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maxTemperature").value(30.0))
                .andExpect(jsonPath("$.data.minTemperature").value(10.0))
                .andExpect(jsonPath("$.data.empty").doesNotExist());
    }

    // ==================== 删除与缓存 ====================

    @Test
    @DisplayName("删除：成功一次，第二次 code 404")
    void delete_shouldRemoveOnce() throws Exception {
        mockMvc.perform(post("/api/sensor").contentType(MediaType.APPLICATION_JSON)
                .content("{\"houseId\":7,\"temperature\":6.6,\"humidity\":66,\"time\":\"2026-10-12T06:00:00\"}"))
                .andExpect(status().isOk());

        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM sensor WHERE house_id = 7 AND `time` = '2026-10-12 06:00:00'", Long.class);
        assertNotNull(id);

        mockMvc.perform(delete("/api/sensor/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(delete("/api/sensor/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sensor WHERE id = " + id, Integer.class);
        assertEquals(0, count);
    }

    @Test
    @DisplayName("缓存：写操作后受影响的 key 被立即清理")
    void write_shouldEvictAffectedCacheKeys() throws Exception {
        // 先读一次，把 list 与 house:7 的缓存暖起来
        mockMvc.perform(get("/api/sensor/list")).andExpect(status().isOk());
        mockMvc.perform(get("/api/sensor/house/7")).andExpect(status().isOk());
        assertTrue(Boolean.TRUE.equals(redisTemplate.hasKey(SENSOR_LIST_KEY)), "列表缓存应已生成");

        mockMvc.perform(post("/api/sensor").contentType(MediaType.APPLICATION_JSON)
                .content("{\"houseId\":7,\"temperature\":7.7,\"humidity\":77,\"time\":\"2026-10-13T07:00:00\"}"))
                .andExpect(status().isOk());

        assertFalse(Boolean.TRUE.equals(redisTemplate.hasKey(SENSOR_LIST_KEY)), "写后列表缓存应被清掉");
        assertFalse(Boolean.TRUE.equals(redisTemplate.hasKey(HOUSE_KEY_PREFIX + 7)), "写后该棚屋缓存应被清掉");
    }
}
