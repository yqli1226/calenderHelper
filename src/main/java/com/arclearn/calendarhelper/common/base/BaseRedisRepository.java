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

    /**
     * 设置带有生存时间(TTL)的键值对
     *
     * @param id 键的唯一标识
     * @param value 要设置的值
     * @param timeout 键的生存时间
     */
    public void setWithTtl(Object id, String value, Duration timeout) {
        redisTemplate.opsForValue().set(buildKey(id), value, timeout);
    }

    public String get(Object id) {
        return redisTemplate.opsForValue().get(buildKey(id));
    }

    public Boolean hasKey(Object id) {
        return redisTemplate.hasKey(buildKey(id));
    }

    /**
     * 设置指定key的过期时间
     * @param id 对象的唯一标识，用于构建redis中的key
     * @param timeout 过期时间，使用Duration类表示时间长度
     */
    public void expire(Object id, Duration timeout) {
        redisTemplate.expire(buildKey(id), timeout);
    }
}
