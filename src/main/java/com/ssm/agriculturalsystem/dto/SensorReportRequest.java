package com.ssm.agriculturalsystem.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDateTime;

/**
 * 上报一条传感器数据的请求体。
 *
 * <p>这里只声明「形状与范围」约束（Controller 层 {@code @Valid} 触发，失败 400）；
 * 「时间不能是未来」这类相对当前时间的判断放在 Controller 方法体里。</p>
 *
 * <p>{@code time} 精确到毫秒：同一 {@code houseId + time} 视为同一条数据，
 * 重复上报由 upsert 覆盖旧值（见 {@code sensor} 的 {@code uk_house_time} 唯一键）。</p>
 */
public record SensorReportRequest(

        @NotNull(message = "houseId 不能为空")
        @Positive(message = "houseId 必须为正整数")
        Long houseId,

        @NotNull(message = "temperature 不能为空")
        @DecimalMin(value = "-40.0", message = "温度不能低于 -40℃")
        @DecimalMax(value = "80.0", message = "温度不能高于 80℃")
        Double temperature,

        @NotNull(message = "humidity 不能为空")
        @DecimalMin(value = "0.0", message = "湿度不能低于 0%")
        @DecimalMax(value = "100.0", message = "湿度不能高于 100%")
        Double humidity,

        @NotNull(message = "采集时间不能为空")
        LocalDateTime time) {
}
