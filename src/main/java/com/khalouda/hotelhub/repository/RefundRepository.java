package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.Refund;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RefundRepository extends BaseMapper<Refund> {
}
