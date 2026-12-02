package com.ssm.agriculturalsystem.dto;

import java.math.BigDecimal;

/**
 * 聚合曲线上的一个点（按小时或按天聚合）。
 *
 * <p>{@code bucket} 是格式化后的时间桶文本：小时粒度 {@code 2026-12-02 14:00:00}，
 * 天粒度 {@code 2026-12-02}。没有数据的桶不会出现在结果里，补点由前端按需处理。</p>
 */
public record CurvePoint(
        String bucket,
        Long sampleCount,
        BigDecimal avgTemperature,
        BigDecimal maxTemperature,
        BigDecimal minTemperature,
        BigDecimal avgHumidity,
        BigDecimal maxHumidity,
        BigDecimal minHumidity) {
}
