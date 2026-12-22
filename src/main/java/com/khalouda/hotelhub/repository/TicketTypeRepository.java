package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.TicketType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface TicketTypeRepository extends BaseMapper<TicketType> {

    @Update("UPDATE ticket_type SET remaining = remaining - #{qty}, version = version + 1, updated_at = NOW() "
            + "WHERE id = #{id} AND remaining >= #{qty}")
    int deductRemaining(@Param("id") Long id, @Param("qty") int qty);

    @Update("UPDATE ticket_type SET remaining = remaining + #{qty}, version = version + 1, updated_at = NOW() "
            + "WHERE id = #{id}")
    int restoreRemaining(@Param("id") Long id, @Param("qty") int qty);
}
