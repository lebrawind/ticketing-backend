package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.ConsumeLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ConsumeLogRepository extends BaseMapper<ConsumeLog> {
}
