package com.ssm.agriculturalsystem.service.impl;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.ssm.agriculturalsystem.common.PageResult;
import com.ssm.agriculturalsystem.common.enums.Granularity;
import com.ssm.agriculturalsystem.dto.CurvePoint;
import com.ssm.agriculturalsystem.dto.SensorExtremes;
import com.ssm.agriculturalsystem.entity.Sensor;
import com.ssm.agriculturalsystem.mapper.SensorMapper;
import com.ssm.agriculturalsystem.service.SensorService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 传感器业务实现。
 *
 * <p>读路径采用 Cache-Aside：只有 list / 按棚屋 / 最近一条走 Redis；
 * 时间段、曲线、极值直接查库（参数组合无限，缓存命中率低又难失效）。</p>
 *
 * <p>写路径（上报单条/批量、删除）成功后调用 {@link #evictAfterWrite(Collection)}：
 * 列表缓存必然受影响，按棚屋与最近一条只清受影响的那几个 houseId。</p>
 */
@Slf4j
@Service
public class SensorServiceImpl implements SensorService {

    private static final String KEY_SENSOR_LIST = "greenhouse:sensor:list";
    private static final String KEY_SENSOR_HOUSE_PREFIX = "greenhouse:sensor:house:";
    private static final String KEY_SENSOR_LATEST_SUFFIX = ":latest";

    /** 小时/天两种粒度的 DATE_FORMAT 格式串（在 MySQL 侧格式化，避免把整段数据拉到应用层）。 */
    private static final String PATTERN_HOUR = "%Y-%m-%d %H:00:00";
    private static final String PATTERN_DAY = "%Y-%m-%d";

    private static final TypeReference<List<Sensor>> SENSOR_LIST_TYPE = new TypeReference<>() {
    };
    private static final TypeReference<Sensor> SENSOR_TYPE = new TypeReference<>() {
    };

    @Autowired
    SensorMapper sensorMapper;

    @Autowired
    StringRedisTemplate stringRedisTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Value("${app.cache.sensor-list-ttl-seconds:60}")
    private long listCacheTtlSeconds;

    @Value("${app.cache.sensor-house-ttl-seconds:300}")
    private long houseCacheTtlSeconds;

    @Value("${app.cache.sensor-latest-ttl-seconds:30}")
    private long latestCacheTtlSeconds;

    // ==================== 读 ====================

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
        putCache(key, sensors, houseCacheTtlSeconds, "棚屋传感器列表");
        return sensors;
    }

    @Override
    public PageResult<Sensor> pageByHouseAndRange(Long houseId, LocalDateTime from,
                                                  LocalDateTime to, int page, int size) {
        long total = sensorMapper.countByHouseAndRange(houseId, from, to);
        if (total == 0) {
            return new PageResult<>(0, page, size, List.of());
        }
        int offset = (page - 1) * size;
        List<Sensor> list = sensorMapper.pageByHouseAndRange(houseId, from, to, offset, size);
        return new PageResult<>(total, page, size, list);
    }

    @Override
    public Sensor latestByHouse(Long houseId) {
        String key = latestKey(houseId);
        Sensor cached = getCache(key, SENSOR_TYPE, "棚屋最新数据");
        if (cached != null) {
            return cached;
        }
        Sensor latest = sensorMapper.latestByHouse(houseId);
        // 不缓存 null：没有数据时下次仍查库；一旦有上报，evictAfterWrite 会清掉这个 key
        if (latest != null) {
            putCache(key, latest, latestCacheTtlSeconds, "棚屋最新数据");
        }
        return latest;
    }

    @Override
    public List<CurvePoint> curve(Long houseId, LocalDateTime from, LocalDateTime to, Granularity granularity) {
        String pattern = granularity == Granularity.DAY ? PATTERN_DAY : PATTERN_HOUR;
        return sensorMapper.curve(houseId, from, to, pattern);
    }

    @Override
    public SensorExtremes extremes(Long houseId, LocalDateTime from, LocalDateTime to) {
        return sensorMapper.extremes(houseId, from, to);
    }

    // ==================== 写 ====================

    @Override
    public Long report(Sensor sensor) {
        sensorMapper.upsert(sensor);
        evictAfterWrite(Set.of(sensor.getHouseId()));
        log.debug("上报传感器数据，houseId={}，time={}，id={}", sensor.getHouseId(), sensor.getTime(), sensor.getId());
        return sensor.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int reportBatch(List<Sensor> sensors) {
        int rows = sensorMapper.batchUpsert(sensors);
        // 清缓存与写库同一事务：万一提交失败，也只是多清一次（冷缓存是安全方向），不会留下脏缓存
        Set<Long> houseIds = new LinkedHashSet<>();
        for (Sensor sensor : sensors) {
            houseIds.add(sensor.getHouseId());
        }
        evictAfterWrite(houseIds);
        log.debug("批量上报 {} 条，影响 {} 行，涉及棚屋 {}", sensors.size(), rows, houseIds);
        return rows;
    }

    @Override
    public int deleteById(Long id) {
        Sensor existing = sensorMapper.selectById(id);
        if (existing == null) {
            return 0;
        }
        int rows = sensorMapper.deleteById(id);
        if (rows > 0) {
            evictAfterWrite(Set.of(existing.getHouseId()));
            log.debug("删除传感器数据，id={}，houseId={}", id, existing.getHouseId());
        }
        return rows;
    }

    // ==================== 缓存 ====================

    /**
     * 写操作后清理受影响的缓存。
     *
     * <p>列表缓存必然受影响；按棚屋与最近一条只清涉及的那些棚屋，避免把无关缓存一起打掉。
     * 宁可多清不可漏清——事务回滚时最多白清一次。</p>
     */
    private void evictAfterWrite(Collection<Long> houseIds) {
        deleteKey(KEY_SENSOR_LIST, "传感器列表");
        if (houseIds == null) {
            return;
        }
        Set<Long> distinct = new LinkedHashSet<>(houseIds);
        distinct.remove(null);
        for (Long houseId : distinct) {
            deleteKey(KEY_SENSOR_HOUSE_PREFIX + houseId, "棚屋传感器列表");
            deleteKey(latestKey(houseId), "棚屋最新数据");
        }
    }

    private String latestKey(Long houseId) {
        return KEY_SENSOR_HOUSE_PREFIX + houseId + KEY_SENSOR_LATEST_SUFFIX;
    }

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
            log.warn("读取{}缓存失败，降级查库，key={}，原因={}", label, key, e.getMessage());
            return null;
        }
    }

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
        deleteKey(latestKey(houseId), "棚屋最新数据");
    }
}
