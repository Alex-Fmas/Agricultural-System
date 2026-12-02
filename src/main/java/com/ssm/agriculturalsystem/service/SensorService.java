package com.ssm.agriculturalsystem.service;

import com.ssm.agriculturalsystem.common.PageResult;
import com.ssm.agriculturalsystem.common.enums.Granularity;
import com.ssm.agriculturalsystem.dto.CurvePoint;
import com.ssm.agriculturalsystem.dto.SensorExtremes;
import com.ssm.agriculturalsystem.entity.Sensor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 传感器业务接口。
 *
 * <p><strong>项目约定：Service 不校验输入。</strong>
 * 时间范围跨度、批量条数上限、数值合理区间、时间是否未来等，全部由 Controller 判断；
 * 这里只做「按参数执行」，写方法用影响行数/自增 id 表达结果。</p>
 *
 * <p>缓存策略：只有 list / 按棚屋 / 最近一条三类查询走 Redis（TTL 60s / 300s / 30s）；
 * 时间段、曲线、极值不缓存（参数组合无限，命中率低且难失效）。
 * 任何写操作都会调用内部方法清理受影响棚屋的相关 key。</p>
 */
public interface SensorService {

    List<Sensor> listSensor();

    List<Sensor> selectByHouseId(Long houseId);

    // ---------------- 查询 ----------------

    /**
     * 按棚屋 + 时间范围分页查询，左闭右开 {@code [from, to)}，按 time 升序。
     *
     * @param page 页码，从 1 开始（Controller 已保证 ≥1）
     * @param size 每页条数（Controller 已保证在 1~500）
     */
    PageResult<Sensor> pageByHouseAndRange(Long houseId, LocalDateTime from, LocalDateTime to, int page, int size);

    /** 该棚屋时间最新的一条；无数据返回 null（Controller 转 SENSOR_NOT_FOUND）。 */
    Sensor latestByHouse(Long houseId);

    /** 聚合曲线（小时/天），无数据返回空列表。 */
    List<CurvePoint> curve(Long houseId, LocalDateTime from, LocalDateTime to, Granularity granularity);

    /** 时间段内的温度/湿度极值（不带发生时间）；无数据时各字段为 null。 */
    SensorExtremes extremes(Long houseId, LocalDateTime from, LocalDateTime to);

    // ---------------- 写入 ----------------

    /**
     * 上报单条：按 {@code (house_id, time)} upsert，重复上报以新数据为准并返回成功。
     *
     * @return 记录 id（新建或已存在）
     */
    Long report(Sensor sensor);

    /**
     * 批量上报：单事务，<strong>要么全成功、要么全失败</strong>，任一条异常整体回滚。
     *
     * @return 影响行数（MySQL 对 upsert 的计数：新增算 1、更新算 2，仅供日志参考）
     */
    int reportBatch(List<Sensor> sensors);

    /**
     * 物理删除一条。
     *
     * <p>会先查出该条属于哪个棚屋，删除后清理该棚屋的相关缓存。</p>
     *
     * @return 影响行数，0 表示 id 不存在
     */
    int deleteById(Long id);

    // ---------------- 缓存维护 ----------------

    void evictListCache();

    void evictHouseCache(Long houseId);
}
