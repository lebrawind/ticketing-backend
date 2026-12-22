package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.TicketType;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TicketTypeRepository extends BaseMapper<TicketType> {
}
