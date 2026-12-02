show databases;
use greenhouse;
show tables ;
-- 注意：time 用 DATETIME(3)（毫秒），(house_id, time) 唯一键既用于上报幂等，
-- 也直接支撑「按棚屋 + 时间范围」查询，因此不再需要额外的 idx_house_time（会重复写放大）
CREATE TABLE IF NOT EXISTS sensor (
                        id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
                        house_id BIGINT NOT NULL COMMENT '房屋ID',
                        temperature DECIMAL(5,2) COMMENT '温度',
                        humidity DECIMAL(5,2) COMMENT '湿度',
                        `time` DATETIME(3) NOT NULL COMMENT '采集时间（毫秒）',
                        UNIQUE KEY uk_house_time (house_id, `time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO sensor (house_id, temperature, humidity, `time`) VALUES
                                                                 (1, 25.60, 48.20, '2026-11-10 08:30:00'),
                                                                 (1, 26.10, 47.50, '2026-11-10 09:00:00'),
                                                                 (2, 22.80, 55.30, '2026-11-10 09:00:00')
ON DUPLICATE KEY UPDATE
    temperature = VALUES(temperature),
    humidity    = VALUES(humidity);
