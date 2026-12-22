package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.Booking;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BookingRepository extends BaseMapper<Booking> {
}
