package com.ssm.agriculturalsystem.common.enums;

import lombok.Getter;

/**
 * 聚合曲线的粒度。
 *
 * <p>当前没有定时任务，曲线是**实时从明细表聚合**的；等小时/天统计表落地后，
 * 只需在 Service 里把数据源换成统计表，接口契约不变。</p>
 */
@Getter
public enum Granularity {

    /** 按小时，时间桶形如 2026-12-02 14:00:00 */
    HOUR("小时"),

    /** 按天，时间桶形如 2026-12-02 */
    DAY("天");

    private final String label;

    Granularity(String label) {
        this.label = label;
    }

    /** 解析查询参数，大小写不敏感；非法值返回 null，由 Controller 转 400。 */
    public static Granularity of(String value) {
        if (value == null) {
            return null;
        }
        for (Granularity g : values()) {
            if (g.name().equalsIgnoreCase(value.trim())) {
                return g;
            }
        }
        return null;
    }
}
