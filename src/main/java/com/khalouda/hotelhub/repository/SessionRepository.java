package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.Session;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SessionRepository extends BaseMapper<Session> {

    @Update("UPDATE ticketing_session SET available_quota = available_quota - #{qty}, version = version + 1, "
            + "updated_at = NOW() WHERE id = #{id} AND available_quota >= #{qty}")
    int deductQuota(@Param("id") Long id, @Param("qty") int qty);

    @Update("UPDATE ticketing_session SET available_quota = available_quota + #{qty}, version = version + 1, "
            + "updated_at = NOW() WHERE id = #{id}")
    int restoreQuota(@Param("id") Long id, @Param("qty") int qty);
}
