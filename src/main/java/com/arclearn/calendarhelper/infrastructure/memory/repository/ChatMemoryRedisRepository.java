package com.arclearn.calendarhelper.infrastructure.memory.repository;

import com.arclearn.calendarhelper.common.base.BaseRedisRepository;
import com.arclearn.calendarhelper.common.enmu.RedisPrefixEnum;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.List;

@Repository
public class ChatMemoryRedisRepository extends BaseRedisRepository {

    // 定义前缀
    private static final String CHAT_MEMORY_PREFIX = RedisPrefixEnum.CALENDAR_WM_SESSION.getPrefix();
    // 定义过期时间
    private static final Duration TTL = Duration.ofHours(24);

    public ChatMemoryRedisRepository(RedisTemplate<String, String> redisTemplate) {
        super(redisTemplate);
    }

    @Override
    protected String getPrefix() {
        return CHAT_MEMORY_PREFIX;
    }

    /**
     * 获取对话记忆并滑动续期
     * @param memoryId 飞书的 OpenId
     * @return 聊天消息列表
     */
    public List<ChatMessage> getMessage(Object memoryId) {
        // 调用父类的 get 方法
        String json = super.get(memoryId);

        if (json != null) {
            // 调用父类的 expire 方法进行滑动续期
            super.expire(memoryId, TTL);
            return ChatMessageDeserializer.messagesFromJson(json);
        }
        return null;
    }

    /**
     * 保存对话记忆
     * @param memoryId 飞书的 OpenId
     * @param messages 聊天消息列表
     */
    public void save(Object memoryId, List<ChatMessage> messages) {
        String json = ChatMessageSerializer.messagesToJson(messages);
        // 调用父类的 setWithTtl 方法
        super.setWithTtl(memoryId, json, TTL);
    }

    /**
     * 删除对话记忆
     * @param memoryId 飞书的 OpenId
     */
    public void delete(Object memoryId) {
        // 直接使用父类的 redisTemplate 进行删除操作
        redisTemplate.delete(buildKey(memoryId));
    }
}