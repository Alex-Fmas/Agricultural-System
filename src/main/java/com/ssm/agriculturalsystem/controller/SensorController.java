package com.ssm.agriculturalsystem.controller;

import com.ssm.agriculturalsystem.common.PageResult;
import com.ssm.agriculturalsystem.common.Result;
import com.ssm.agriculturalsystem.common.enums.Granularity;
import com.ssm.agriculturalsystem.common.enums.ResultCode;
import com.ssm.agriculturalsystem.common.exception.BizException;
import com.ssm.agriculturalsystem.dto.CurvePoint;
import com.ssm.agriculturalsystem.dto.SensorExtremes;
import com.ssm.agriculturalsystem.dto.SensorReportRequest;
import com.ssm.agriculturalsystem.entity.Sensor;
import com.ssm.agriculturalsystem.service.SensorService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * 传感器接口。
 *
 * <p>与 {@code SysUserController} 相同：<strong>所有输入校验在这一层完成</strong>，Service 只按参数执行。
 * 校验分三类：</p>
 * <ul>
 *   <li>注解约束：{@code @Positive}（id）、{@code @Valid}（上报体）、{@code @Size}（批量条数）；</li>
 *   <li>相对当前时间的判断：采集时间不得晚于「现在 + 1 分钟」；</li>
 *   <li>组合条件：{@code from < to}、跨度上限、分页边界。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/sensor")
public class SensorController {

    /** 批量上报上限，与 {@code @Size} 注解保持一致（注解值必须是编译期常量，故两处都写）。 */
    private static final int MAX_BATCH_SIZE = 500;

    /** 允许的设备时钟超前量，避免设备与服务器几秒误差导致上报被拒。 */
    private static final long CLOCK_SKEW_MINUTES = 1;

    @Autowired
    SensorService sensorService;

    @Value("${app.query.max-range-days:7}")
    private long maxRangeDays;

    @Value("${app.query.max-day-range-days:90}")
    private long maxDayRangeDays;

    @Value("${app.query.max-page-size:500}")
    private int maxPageSize;

    // ==================== 已有查询 ====================

    @GetMapping("/list")
    public Result<List<Sensor>> listSensor() {
        return Result.success(sensorService.listSensor());
    }

    /**
     * 按棚屋查询传感器数据。
     *
     * <p>查不到数据时返回 {@link ResultCode#SENSOR_NOT_FOUND}（code=404 +「没有找到传感器数据」），
     * 但 HTTP 状态仍是 200 —— 本项目的约定是「业务结果看 body 里的 code」。</p>
     */
    @GetMapping("/house/{houseId}")
    public Result<List<Sensor>> selectByHouseId(
            @PathVariable @Positive(message = "houseId 必须为正整数") Long houseId) {
        List<Sensor> sensors = sensorService.selectByHouseId(houseId);
        if (sensors == null || sensors.isEmpty()) {
            return Result.error(ResultCode.SENSOR_NOT_FOUND);
        }
        return Result.success(sensors);
    }

    // ==================== 时间段 / 最新 / 聚合 ====================

    /**
     * 按棚屋 + 时间范围分页查询，左闭右开 {@code [from, to)}，按采集时间升序。
     *
     * <p>跨度超限直接 400，避免一次捞出整张表。</p>
     */
    @GetMapping("/range")
    public Result<PageResult<Sensor>> pageByRange(
            @RequestParam @Positive(message = "houseId 必须为正整数") Long houseId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "100") int size) {

        String error = checkRange(from, to, maxRangeDays);
        if (error != null) {
            throw new BizException(ResultCode.PARAM_ERROR, error);
        }
        if (page < 1) {
            throw new BizException(ResultCode.PARAM_ERROR, "page 必须从 1 开始");
        }
        if (size < 1 || size > maxPageSize) {
            throw new BizException(ResultCode.PARAM_ERROR, "size 必须在 1~" + maxPageSize + " 之间");
        }
        return Result.success(sensorService.pageByHouseAndRange(houseId, from, to, page, size));
    }

    /** 该棚屋最近一条（按采集时间，不按 id）。 */
    @GetMapping("/latest/{houseId}")
    public Result<Sensor> latest(
            @PathVariable @Positive(message = "houseId 必须为正整数") Long houseId) {
        Sensor latest = sensorService.latestByHouse(houseId);
        if (latest == null) {
            return Result.error(ResultCode.SENSOR_NOT_FOUND);
        }
        return Result.success(latest);
    }

    /**
     * 聚合曲线。{@code granularity} 支持 HOUR / DAY（大小写不敏感）。
     *
     * <p>当前没有定时任务，曲线是实时从明细表聚合的；跨度上限分别为
     * {@code app.query.max-range-days}（小时）与 {@code app.query.max-day-range-days}（天）。</p>
     */
    @GetMapping("/curve")
    public Result<List<CurvePoint>> curve(
            @RequestParam @Positive(message = "houseId 必须为正整数") Long houseId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "HOUR") String granularity) {

        Granularity g = Granularity.of(granularity);
        if (g == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "granularity 只能是 HOUR 或 DAY");
        }
        String error = checkRange(from, to, g == Granularity.DAY ? maxDayRangeDays : maxRangeDays);
        if (error != null) {
            throw new BizException(ResultCode.PARAM_ERROR, error);
        }
        return Result.success(sensorService.curve(houseId, from, to, g));
    }

    /** 时间段内的温度/湿度极值（不带发生时间）；无数据返回 SENSOR_NOT_FOUND。 */
    @GetMapping("/extremes")
    public Result<SensorExtremes> extremes(
            @RequestParam @Positive(message = "houseId 必须为正整数") Long houseId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {

        String error = checkRange(from, to, maxRangeDays);
        if (error != null) {
            throw new BizException(ResultCode.PARAM_ERROR, error);
        }
        SensorExtremes extremes = sensorService.extremes(houseId, from, to);
        if (extremes == null || extremes.isEmpty()) {
            return Result.error(ResultCode.SENSOR_NOT_FOUND);
        }
        return Result.success(extremes);
    }

    // ==================== 上报 / 删除 ====================

    /** 上报单条：同 {@code houseId + time} 重复上报会覆盖旧值并返回成功（幂等）。 */
    @PostMapping
    public Result<Long> report(@Valid @RequestBody SensorReportRequest request) {
        String error = checkReportTime(request.time());
        if (error != null) {
            throw new BizException(ResultCode.PARAM_ERROR, error);
        }
        Long id = sensorService.report(toEntity(request));
        return Result.success(id, "上报成功");
    }

    /**
     * 批量上报：单事务，<strong>要么全成功要么全失败</strong>。
     *
     * <p>{@code @Size(max=500)} 由方法参数校验拦截，超过直接 400，不进 Service。</p>
     */
    @PostMapping("/batch")
    public Result<Integer> reportBatch(
            @RequestBody @Size(min = 1, max = MAX_BATCH_SIZE, message = "单次上报需在 1~500 条之间")
            List<@Valid SensorReportRequest> requests) {

        List<Sensor> sensors = new ArrayList<>(requests.size());
        for (int i = 0; i < requests.size(); i++) {
            SensorReportRequest request = requests.get(i);
            String error = checkReportTime(request.time());
            if (error != null) {
                throw new BizException(ResultCode.PARAM_ERROR, "第 " + (i + 1) + " 条：" + error);
            }
            sensors.add(toEntity(request));
        }

        sensorService.reportBatch(sensors);
        return Result.success(sensors.size(), "已上报 " + sensors.size() + " 条");
    }

    /** 物理删除一条；删除后清理该棚屋的相关缓存。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable @Positive(message = "id 必须为正整数") Long id) {
        int rows = sensorService.deleteById(id);
        if (rows == 0) {
            return Result.error(ResultCode.SENSOR_NOT_FOUND);
        }
        return Result.success(null, "已删除");
    }

    // ==================== 内部工具 ====================

    /** 校验时间范围：非空、from < to、跨度不超过上限。通过返回 null，否则返回提示语。 */
    private String checkRange(LocalDateTime from, LocalDateTime to, long maxDays) {
        if (from == null || to == null) {
            return "from / to 不能为空";
        }
        if (!from.isBefore(to)) {
            return "from 必须早于 to";
        }
        if (ChronoUnit.DAYS.between(from, to) > maxDays) {
            return "查询跨度不能超过 " + maxDays + " 天";
        }
        return null;
    }

    /** 采集时间不得晚于「现在 + 允许的时钟偏差」。 */
    private String checkReportTime(LocalDateTime time) {
        if (time == null) {
            return "采集时间不能为空";
        }
        if (time.isAfter(LocalDateTime.now().plusMinutes(CLOCK_SKEW_MINUTES))) {
            return "采集时间不能晚于当前时间";
        }
        return null;
    }

    private Sensor toEntity(SensorReportRequest request) {
        Sensor sensor = new Sensor();
        sensor.setHouseId(request.houseId());
        sensor.setTemperature(request.temperature());
        sensor.setHumidity(request.humidity());
        sensor.setTime(request.time());
        return sensor;
    }
}
