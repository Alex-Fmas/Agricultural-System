package com.ssm.agriculturalsystem.controller;

import com.ssm.agriculturalsystem.common.Result;
import com.ssm.agriculturalsystem.common.enums.ResultCode;
import com.ssm.agriculturalsystem.entity.Sensor;
import com.ssm.agriculturalsystem.service.SensorService;
import jakarta.validation.constraints.Positive;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/sensor")
public class SensorController {
    @Autowired
    SensorService sensorService;

    @GetMapping("/list")
    public Result<List<Sensor>> listSensor() {
        List<Sensor> sensors = sensorService.listSensor();
        return Result.success(sensors);
    }

    /**
     * 按棚屋查询传感器数据。
     *
     * <p>houseId 是路径参数，所以「非空」是天然成立的（缺这段就匹配不到路由），
     * 真正要约束的是「必须为正整数」：非数字由类型转换失败拦下，0/负数由 {@link Positive} 拦下，
     * 两者都返回 400。</p>
     *
     * <p>查不到数据时返回 {@link ResultCode#SENSOR_NOT_FOUND}（code=404 +「没有找到传感器数据」），
     * 但 HTTP 状态仍是 200 —— 本项目的约定是「业务结果看 body 里的 code」，只有抛异常才对齐 HTTP 状态。</p>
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

}
