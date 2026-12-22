package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.RefundRule;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface RefundRuleRepository extends BaseMapper<RefundRule> {
}
