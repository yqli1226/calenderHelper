package com.arclearn.calendarhelper.infrastructure.memory.repository;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.List;

@Repository
public class ChatMemoryRedisRepository {
    // 命名空间为calendar:wm:session:{userId}
    private final String CHAT_MEMORY_PREFIX = "calendar:wm:session:";
    private final RedisTemplate<String, String> redisTemplate;

    private static final Duration TTL = Duration.ofHours(24);

    public ChatMemoryRedisRepository (RedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 滑动续期
     * @param memoryId userId即飞书的OpenId
     * @return WM
     */
    public List<ChatMessage> get(Object memoryId) {
        String key = buildKey(memoryId);
        String json = redisTemplate.opsForValue().get(key);

        if (json != null) {
            redisTemplate.expire(key, TTL);
            return ChatMessageDeserializer.messagesFromJson(json);
        }
        return null;
    }

    public void save(Object memoryId, List<ChatMessage> messages) {
        String key = buildKey(memoryId);
        String json = ChatMessageSerializer.messagesToJson(messages);
        redisTemplate.opsForValue().set(key, json, TTL);
    }

    public void delete(Object memoryId) {
        String key = buildKey(memoryId);
        redisTemplate.delete(key);
    }

    private String buildKey(Object memoryId) {
        return CHAT_MEMORY_PREFIX + memoryId.toString();
    }

}
