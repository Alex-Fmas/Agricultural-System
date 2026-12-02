package com.ssm.agriculturalsystem.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import com.ssm.agriculturalsystem.dto.CurvePoint;
import com.ssm.agriculturalsystem.dto.SensorExtremes;
import com.ssm.agriculturalsystem.entity.Sensor;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SensorMapper {

    // ---------------- 查询 ----------------

    List<Sensor> listSensor();

    List<Sensor> selectByHouseId(Long houseId);

    Sensor selectById(Long id);

    /** 按棚屋 + 时间范围分页，左闭右开 [from, to)，按 time 升序。 */
    List<Sensor> pageByHouseAndRange(@Param("houseId") Long houseId,
                                     @Param("from") LocalDateTime from,
                                     @Param("to") LocalDateTime to,
                                     @Param("offset") int offset,
                                     @Param("limit") int limit);

    long countByHouseAndRange(@Param("houseId") Long houseId,
                              @Param("from") LocalDateTime from,
                              @Param("to") LocalDateTime to);

    /** 该棚屋时间最新的一条（按 time 排序，不按 id——补录数据会让 id 与时间不同序）。 */
    Sensor latestByHouse(Long houseId);

    /** 聚合曲线，{@code pattern} 为 MySQL DATE_FORMAT 的格式串（小时/天）。 */
    List<CurvePoint> curve(@Param("houseId") Long houseId,
                           @Param("from") LocalDateTime from,
                           @Param("to") LocalDateTime to,
                           @Param("pattern") String pattern);

    /** 时间段内极值，无数据时各字段为 null。 */
    SensorExtremes extremes(@Param("houseId") Long houseId,
                            @Param("from") LocalDateTime from,
                            @Param("to") LocalDateTime to);

    // ---------------- 写入 ----------------

    /**
     * 上报单条：按 {@code (house_id, time)} 唯一键 upsert，已存在则覆盖温湿度。
     *
     * <p>执行后把命中行的 id 回填到入参对象的 {@code id} 字段（新建或已存在都能拿到）。</p>
     */
    int upsert(Sensor sensor);

    /** 批量 upsert，单条 SQL，需在事务中调用。 */
    int batchUpsert(@Param("list") List<Sensor> list);

    /** 物理删除，返回影响行数。 */
    int deleteById(Long id);
}
