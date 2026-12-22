package com.khalouda.hotelhub.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.khalouda.hotelhub.model.entity.Token;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;
import java.util.Optional;

@Mapper
public interface TokenRepository extends BaseMapper<Token> {

    default List<Token> findAllValidTokensByUserId(Long userId) {
        return selectList(new QueryWrapper<Token>()
                .eq("user_id", userId)
                .and(w -> w.eq("expired", false).or().eq("revoked", false)));
    }

    default Optional<Token> findByToken(String token) {
        return Optional.ofNullable(selectOne(new QueryWrapper<Token>().eq("token", token)));
    }
}
