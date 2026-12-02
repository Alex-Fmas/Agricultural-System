package com.ssm.agriculturalsystem.service;

import com.ssm.agriculturalsystem.entity.Sensor;
import java.util.List;

public interface SensorService {

    /**
     * 获取传感器数据列表（走 Redis 旁路缓存，缓存 miss 时查库并回写）。
     */
    List<Sensor> listSensor();

    /**
     * 根据 houseId 获取该棚屋的传感器数据（走 Redis 旁路缓存，key 为 {@code greenhouse:sensor:house:<houseId>}）。
     *
     * @param houseId 棚屋 ID（与表的 bigint 对齐），调用方需保证为正整数
     * @return 该棚屋的数据；没有数据时返回空列表（不会返回 null），
     *         由 Controller 统一转成 {@code ResultCode.SENSOR_NOT_FOUND}
     */
    List<Sensor> selectByHouseId(Long houseId);

    /**
     * 清除列表缓存。
     *
     * <p>凡是会改变 {@code sensor} 表的写操作，<strong>成功后必须调用本方法</strong>，
     * 否则列表接口最长要等 TTL 到期才能看到新数据。当前尚无写接口，故没有调用方。</p>
     */
    void evictListCache();

    /**
     * 清除单个棚屋的缓存（写操作后与 {@link #evictListCache()} 一起调用）。
     *
     * <p>只清对应 houseId 的 key，避免把其它棚屋的缓存也打掉。</p>
     */
    void evictHouseCache(Long houseId);
}
