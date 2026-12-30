package com.khalouda.hotelhub.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class StockRedisService {

    private static final DefaultRedisScript<Long> DECREMENT_SCRIPT = new DefaultRedisScript<>(
            "local stock = tonumber(redis.call('get', KEYS[1])) "
                    + "if stock == nil then return -2 end "
                    + "local qty = tonumber(ARGV[1]) "
                    + "if stock < qty then return -1 end "
                    + "redis.call('decrby', KEYS[1], qty) "
                    + "return stock - qty",
            Long.class
    );

    private static final DefaultRedisScript<Long> RESTORE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('exists', KEYS[1]) == 1 then "
                    + "return redis.call('incrby', KEYS[1], ARGV[1]) "
                    + "end return -1",
            Long.class
    );

    private final StringRedisTemplate redis;

    public void initStock(Long ticketTypeId, int stock) {
        try {
            redis.opsForValue().set(key(ticketTypeId), String.valueOf(stock));
        } catch (Exception e) {
            log.warn("[stock] init failed, fallback to DB: ticketTypeId={} err={}", ticketTypeId, e.getMessage());
        }
    }

    /**
     * Returns remaining stock after deduction, -1 if insufficient, -2 if not initialized,
     * or null when Redis is unavailable (caller falls back to DB checks).
     */
    public Long tryDecrement(Long ticketTypeId, int quantity) {
        try {
            return redis.execute(DECREMENT_SCRIPT, List.of(key(ticketTypeId)), String.valueOf(quantity));
        } catch (Exception e) {
            log.warn("[stock] redis decrement failed, fallback to DB: ticketTypeId={} err={}",
                    ticketTypeId, e.getMessage());
            return null;
        }
    }

    /**
     * Takes {@code quantity} from the Redis counter, seeding it from the database value when
     * the key is missing.
     *
     * @return true if Redis was decremented (the caller must give it back on failure),
     *         false if Redis is unavailable and the database check is the only gate
     * @throws IllegalStateException if Redis says the stock is insufficient
     */
    public boolean reserve(Long ticketTypeId, int dbRemaining, int quantity) {
        Long remaining = tryDecrement(ticketTypeId, quantity);
        if (remaining != null && remaining == -2L) {
            initStock(ticketTypeId, dbRemaining);
            remaining = tryDecrement(ticketTypeId, quantity);
        }
        if (remaining == null) {
            return false;
        }
        if (remaining < 0) {
            throw new IllegalStateException("insufficient ticket quota");
        }
        return true;
    }

    public void increment(Long ticketTypeId, int quantity) {
        try {
            redis.execute(RESTORE_SCRIPT, List.of(key(ticketTypeId)), String.valueOf(quantity));
        } catch (Exception e) {
            log.warn("[stock] redis increment failed: ticketTypeId={} err={}", ticketTypeId, e.getMessage());
        }
    }

    public Integer getStock(Long ticketTypeId) {
        try {
            String value = redis.opsForValue().get(key(ticketTypeId));
            return value == null ? null : Integer.parseInt(value);
        } catch (Exception e) {
            return null;
        }
    }

    private String key(Long ticketTypeId) {
        return "stock:ticket:" + ticketTypeId;
    }
}
