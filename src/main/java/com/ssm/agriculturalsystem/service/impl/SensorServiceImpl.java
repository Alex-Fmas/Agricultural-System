package com.ssm.agriculturalsystem.service.impl;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.ssm.agriculturalsystem.entity.Sensor;
import com.ssm.agriculturalsystem.mapper.SensorMapper;
import com.ssm.agriculturalsystem.service.SensorService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * 传感器业务实现。
 *
 * <p>读路径采用 Cache-Aside（旁路缓存）：先查 Redis，命中直接返回；未命中查 MySQL，
 * 再把结果回写 Redis 并设置 TTL。缓存是**尽力而为**的——Redis 读/写异常只记 warn 日志、
 * 降级为直连数据库，绝不让缓存故障影响接口可用性。</p>
 *
 * <p>两个读接口共用同一套缓存读写方法（{@link #getCache} / {@link #putCache}），
 * 区别只在 key 与 TTL。key 与 TTL 的约定见 {@code docs/PROJECT-STRUCTURE.md} §2.9。</p>
 */
@Slf4j
@Service
public class SensorServiceImpl implements SensorService {

    /**
     * 全量列表缓存 key。
     *
     * <p>命名规范：{@code greenhouse:<模块>:<业务>[:<标识>]}，全小写、冒号分层、不加随机后缀。
     * 与 {@code ConnectionTest} 用的 {@code greenhouse:test:} 前缀区分开，便于运维按前缀清理。</p>
     */
    private static final String KEY_SENSOR_LIST = "greenhouse:sensor:list";

    /** 按棚屋查询的 key 前缀，完整 key 为 {@code greenhouse:sensor:house:<houseId>}。 */
    private static final String KEY_SENSOR_HOUSE_PREFIX = "greenhouse:sensor:house:";

    /** 复用的反序列化类型：两个接口返回的都是 {@code List<Sensor>}。 */
    private static final TypeReference<List<Sensor>> SENSOR_LIST_TYPE = new TypeReference<>() {
    };

    @Autowired
    SensorMapper sensorMapper;

    @Autowired
    StringRedisTemplate stringRedisTemplate;

    @Autowired
    ObjectMapper objectMapper;

    /** 列表缓存存活秒数；<= 0 表示不写缓存（只读不写，便于临时关闭）。 */
    @Value("${app.cache.sensor-list-ttl-seconds:60}")
    private long listCacheTtlSeconds;

    /** 按棚屋查询的缓存存活秒数；<= 0 表示不写缓存。 */
    @Value("${app.cache.sensor-house-ttl-seconds:300}")
    private long houseCacheTtlSeconds;

    @Override
    public List<Sensor> listSensor() {
        List<Sensor> cached = getCache(KEY_SENSOR_LIST, SENSOR_LIST_TYPE, "传感器列表");
        if (cached != null) {
            return cached;
        }

        List<Sensor> sensors = sensorMapper.listSensor();
        putCache(KEY_SENSOR_LIST, sensors, listCacheTtlSeconds, "传感器列表");
        return sensors;
    }

    @Override
    public List<Sensor> selectByHouseId(Long houseId) {
        String key = KEY_SENSOR_HOUSE_PREFIX + houseId;
        List<Sensor> cached = getCache(key, SENSOR_LIST_TYPE, "棚屋传感器列表");
        if (cached != null) {
            return cached;
        }

        List<Sensor> sensors = sensorMapper.selectByHouseId(houseId);
        // 空列表同样缓存：避免「该棚暂无数据」时每次都穿透到数据库
        putCache(key, sensors, houseCacheTtlSeconds, "棚屋传感器列表");
        return sensors;
    }

    /**
     * 通用缓存读取。返回 {@code null} 表示「未命中或不可用」，调用方应回落查库。
     *
     * <p>空列表是**有效值**，会被序列化成 {@code []} 正常返回，不会被当成未命中。</p>
     */
    private <T> T getCache(String key, TypeReference<T> type, String label) {
        try {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (json == null || json.isBlank()) {
                return null;
            }
            T value = objectMapper.readValue(json, type);
            log.debug("{}命中缓存，key={}", label, key);
            return value;
        } catch (Exception e) {
            // 缓存读失败（Redis 不可达、旧数据格式不兼容等）一律降级查库，不向上抛
            log.warn("读取{}缓存失败，降级查库，key={}，原因={}", label, key, e.getMessage());
            return null;
        }
    }

    /** 通用缓存回写；失败只记日志，不影响本次请求结果。 */
    private void putCache(String key, Object value, long ttlSeconds, String label) {
        if (ttlSeconds <= 0) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            stringRedisTemplate.opsForValue().set(key, json, Duration.ofSeconds(ttlSeconds));
            log.debug("{}已写入缓存，key={}，ttl={}s", label, key, ttlSeconds);
        } catch (Exception e) {
            log.warn("写入{}缓存失败，本次结果不回写，key={}，原因={}", label, key, e.getMessage());
        }
    }

    /** 删除单个 key；失败只记日志。 */
    private void deleteKey(String key, String label) {
        try {
            stringRedisTemplate.delete(key);
            log.debug("已清除{}缓存，key={}", label, key);
        } catch (Exception e) {
            log.warn("清除{}缓存失败，key={}，原因={}", label, key, e.getMessage());
        }
    }

    @Override
    public void evictListCache() {
        deleteKey(KEY_SENSOR_LIST, "传感器列表");
    }

    @Override
    public void evictHouseCache(Long houseId) {
        if (houseId == null) {
            return;
        }
        deleteKey(KEY_SENSOR_HOUSE_PREFIX + houseId, "棚屋传感器列表");
    }
}
