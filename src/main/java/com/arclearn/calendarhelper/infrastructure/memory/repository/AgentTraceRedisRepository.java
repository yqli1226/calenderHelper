package com.arclearn.calendarhelper.infrastructure.memory.repository;

import com.arclearn.calendarhelper.common.base.BaseRedisRepository;
import com.arclearn.calendarhelper.common.config.ReactAgentProperties;
import com.arclearn.calendarhelper.common.enmu.RedisPrefixEnum;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;

/**
 * ReAct 独立工作区：按用户消息粒度将工具链快照 JSON 写入 Redis，供排障与 AgentOps；与 LangChain 会话键分离。
 * <p>
 * 键格式见 {@code docs/Redis键前缀管理.md} 与 {@code docs/02.1ReAct增强-Trace守门与工作区.md}。
 */
@Repository
public class AgentTraceRedisRepository extends BaseRedisRepository {

    private final Duration ttl;

    /**
     * @param redisTemplate      Redis 模板
     * @param reactAgentProperties TTL 取自 {@code app.react.trace-ttl-hours}
     */
    public AgentTraceRedisRepository(RedisTemplate<String, String> redisTemplate,
                                     ReactAgentProperties reactAgentProperties) {
        super(redisTemplate);
        this.ttl = Duration.ofHours(Math.max(1, reactAgentProperties.getTraceTtlHours()));
    }

    @Override
    protected String getPrefix() {
        return RedisPrefixEnum.CALENDAR_WM_TRACE.getPrefix();
    }

    /**
     * 写入本轮工具追踪快照 JSON。
     *
     * @param openId    飞书 open_id
     * @param messageId 飞书 message_id
     * @param json      快照正文
     */
    public void saveSnapshot(String openId, String messageId, String json) {
        if (openId == null || messageId == null || json == null) {
            return;
        }
        setWithTtl(openId + ":" + messageId, json, ttl);
    }
}
