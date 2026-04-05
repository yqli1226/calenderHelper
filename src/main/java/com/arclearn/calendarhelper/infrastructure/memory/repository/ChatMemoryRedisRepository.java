package com.arclearn.calendarhelper.infrastructure.memory.repository;

import com.arclearn.calendarhelper.common.base.BaseRedisRepository;
import com.arclearn.calendarhelper.common.enmu.RedisPrefixEnum;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.List;

/**
 * LangChain 会话记忆在 Redis 中的读写（在线热层）；键格式为 {@code <prefix><memoryId>}，前缀见 {@link RedisPrefixEnum#CALENDAR_WM_SESSION}。
 * <p>
 * 长期归档经 MQ 写 MySQL、Redis 未命中时的回填逻辑见 {@link com.arclearn.calendarhelper.core.agent.chatmemory.PersistentRedisChatMemoryStore}
 * 与 {@code docs/01.1agent记忆持久化实现.md}；TTL 与键名见 {@code docs/Redis键前缀管理.md}。
 */
@Repository
public class ChatMemoryRedisRepository extends BaseRedisRepository {

    private static final String CHAT_MEMORY_PREFIX = RedisPrefixEnum.CALENDAR_WM_SESSION.getPrefix();
    private final Duration ttl;

    /**
     * @param redisTemplate Spring Redis 模板
     * @param ttlHours      会话记忆 TTL（小时），对应配置 {@code app.chat-memory.ttl-hours}
     */
    public ChatMemoryRedisRepository(RedisTemplate<String, String> redisTemplate,
                                     @Value("${app.chat-memory.ttl-hours:24}") int ttlHours) {
        super(redisTemplate);
        this.ttl = Duration.ofHours(Math.max(1, ttlHours));
    }

    @Override
    protected String getPrefix() {
        return CHAT_MEMORY_PREFIX;
    }

    /**
     * 获取对话记忆 JSON，命中时按 TTL 续期。
     *
     * @param memoryId LangChain {@code memoryId}，与飞书用户 open_id 一致
     * @return 反序列化后的消息列表；无键时为 {@code null}
     */
    public List<ChatMessage> getMessage(Object memoryId) {
        String json = super.get(memoryId);
        if (json != null) {
            super.expire(memoryId, ttl);
            return ChatMessageDeserializer.messagesFromJson(json);
        }
        return null;
    }

    /**
     * 序列化并写入 Redis，带 TTL。
     *
     * @param memoryId 会话 id
     * @param messages 完整消息列表
     */
    public void save(Object memoryId, List<ChatMessage> messages) {
        String json = ChatMessageSerializer.messagesToJson(messages);
        super.setWithTtl(memoryId, json, ttl);
    }

    /**
     * 删除会话键。
     *
     * @param memoryId 会话 id
     */
    public void delete(Object memoryId) {
        redisTemplate.delete(buildKey(memoryId));
    }
}