package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.User;
import org.apache.ibatis.annotations.Mapper;

import java.util.Optional;

@Mapper
public interface UserRepository extends BaseMapper<User> {

    default Optional<User> findByEmail(String email) {
        return Optional.ofNullable(selectOne(new QueryWrapper<User>().eq("email", email)));
    }
}
