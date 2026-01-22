package com.arclearn.calendarhelper.infrastructure.memory.repository;

import com.arclearn.calendarhelper.common.base.BaseRedisRepository;
import com.arclearn.calendarhelper.common.enmu.RedisPrefixEnum;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;

@Repository
public class UserAuthStatusRepository extends BaseRedisRepository {

    private static  final String AUTH_LOCK_PREFIX = RedisPrefixEnum.CALENDAR_AUTH_CHECK_LOCK.getPrefix();

    public UserAuthStatusRepository(RedisTemplate<String, String> redisTemplate) {
        super(redisTemplate);
    }

    @Override
    protected String getPrefix() {
        return AUTH_LOCK_PREFIX;
    }

    /**
     * 检查并设置防抖锁（原子操作）
     * @return true 如果设置成功（即之前没有锁），false 如果锁已存在
     */
    public boolean trySetCheckLock(String openId, Duration duration) {
        // 使用 setIfAbsent 保证原子性
        return Boolean.TRUE.equals(
                redisTemplate.opsForValue().setIfAbsent(buildKey(openId), "1", duration)
        );
    }
}
