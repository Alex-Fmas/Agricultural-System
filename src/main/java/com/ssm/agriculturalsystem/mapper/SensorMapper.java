package com.ssm.agriculturalsystem.mapper;

import org.apache.ibatis.annotations.Mapper;
import com.ssm.agriculturalsystem.entity.Sensor;

import java.util.List;

@Mapper
public interface SensorMapper {
//    int deleteByPrimaryKey(Integer id);
//
//    int insert(Sensor record);
//
//    int insertSelective(Sensor record);
//
//    Sensor selectByPrimaryKey(Integer id);
//
//    int updateByPrimaryKeySelective(Sensor record);
//
//    int updateByPrimaryKey(Sensor record);
    List<Sensor> selectByHouseId(Long houseId);

    List<Sensor> listSensor();
}
