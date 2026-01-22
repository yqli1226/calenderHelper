package com.arclearn.calendarhelper.core.agent.chatmemory;

import com.arclearn.calendarhelper.core.domain.event.ChatMessageBackupEvent;
import com.arclearn.calendarhelper.infrastructure.memory.repository.ChatMemoryRedisRepository;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class PersistentRedisChatMemoryStore implements ChatMemoryStore {
    private final ChatMemoryRedisRepository redisRepository;
    private final ApplicationEventPublisher eventPublisher;

    public PersistentRedisChatMemoryStore(ChatMemoryRedisRepository redisRepository, ApplicationEventPublisher eventPublisher) {
        this.redisRepository = redisRepository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        // 保证速度，仅从redis中获取
        return redisRepository.getMessage(memoryId) != null ? redisRepository.getMessage(memoryId) : List.of();
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        // 1. 更新redis
        redisRepository.save(memoryId, messages);

        // 2. 异步归档到 MySQL (备份和未来的审计/分析使用)
        eventPublisher.publishEvent(new ChatMessageBackupEvent(memoryId, messages));
    }

    @Override
    public void deleteMessages(Object memoryId) {
        redisRepository.delete(memoryId.toString());
    }


}
