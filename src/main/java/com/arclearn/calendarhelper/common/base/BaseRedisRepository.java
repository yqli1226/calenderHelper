package com.arclearn.calendarhelper.common.base;

import org.springframework.data.redis.core.RedisTemplate;

import java.time.Duration;

public abstract class BaseRedisRepository {
    protected final RedisTemplate<String, String> redisTemplate;

    protected BaseRedisRepository(RedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 获取业务前缀，由子类实现，如 "calendar:wm:session:" 或 "calendar:lock:"
     */
    protected abstract String getPrefix();

    protected String buildKey(Object id) {
        return getPrefix() + id.toString();
    }

    // --- 通用基础能力 ---

    public void setWithTtl(Object id, String value, Duration timeout) {
        redisTemplate.opsForValue().set(buildKey(id), value, timeout);
    }

    public String get(Object id) {
        return redisTemplate.opsForValue().get(buildKey(id));
    }

    public Boolean hasKey(Object id) {
        return redisTemplate.hasKey(buildKey(id));
    }

    public void expire(Object id, Duration timeout) {
        redisTemplate.expire(buildKey(id), timeout);
    }
}
