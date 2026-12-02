package com.ssm.agriculturalsystem.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class Sensor {
    /** ID */
    private Long id;
    /** 棚屋ID */
    private Long houseId;
    /** 温度 */
    private Double temperature;
    /** 湿度 */
    private Double humidity;
    /** 时间 */
    private LocalDateTime time;
}
