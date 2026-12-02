package com.ssm.agriculturalsystem.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;

/**
 * 某棚屋在指定时间段内的极值（按你的要求不带发生时间）。
 *
 * <p>字段全为 {@code null} 表示该时间段内没有任何数据，Controller 会返回
 * {@code SENSOR_NOT_FOUND}。</p>
 */
public record SensorExtremes(
        BigDecimal maxTemperature,
        BigDecimal minTemperature,
        BigDecimal maxHumidity,
        BigDecimal minHumidity) {

    /** 判断用，不参与 JSON 序列化（否则响应里会多出一个 "empty" 字段）。 */
    @JsonIgnore
    public boolean isEmpty() {
        return maxTemperature == null && minTemperature == null
                && maxHumidity == null && minHumidity == null;
    }
}
