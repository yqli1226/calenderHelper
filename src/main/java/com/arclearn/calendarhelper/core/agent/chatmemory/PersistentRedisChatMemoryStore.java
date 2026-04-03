package com.arclearn.calendarhelper.core.agent.chatmemory;

import com.arclearn.calendarhelper.infrastructure.agentmemory.ChatMemoryArchiveNotifier;
import com.arclearn.calendarhelper.infrastructure.agentmemory.ChatMemoryArchiveReader;
import com.arclearn.calendarhelper.infrastructure.memory.repository.ChatMemoryRedisRepository;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * LangChain4j {@link ChatMemoryStore}：在线热路径以 **Redis** 读写（低延迟、带 TTL）；
 * **MySQL** 作为长期归档：写入路径在 Redis 成功后经 **MQ 异步落库**（见 {@code docs/01.1agent记忆持久化实现.md}）。
 * <p>
 * Redis 键由 {@link ChatMemoryRedisRepository} 与 {@link com.arclearn.calendarhelper.common.enmu.RedisPrefixEnum#CALENDAR_WM_SESSION} 拼接；
 * 前缀约定见 {@code docs/Redis键前缀管理.md}。
 * <p>
 * 读路径：先 Redis；未命中且存在 {@link ChatMemoryArchiveReader}（需数据源）时从 MySQL 回填 Redis 再返回，减轻 TTL 导致的「陌生人」断层。
 */
@Component
public class PersistentRedisChatMemoryStore implements ChatMemoryStore {

    private final ChatMemoryRedisRepository redisRepository;
    private final ChatMemoryArchiveNotifier archiveNotifier;
    private final ObjectProvider<ChatMemoryArchiveReader> archiveReaderProvider;

    /**
     * @param redisRepository      Redis 热层
     * @param archiveNotifier      Redis 写成功后投递 MQ（或空实现）
     * @param archiveReaderProvider 可选 MySQL 读回灌（无数据源时不注册 Bean）
     */
    public PersistentRedisChatMemoryStore(ChatMemoryRedisRepository redisRepository,
                                          ChatMemoryArchiveNotifier archiveNotifier,
                                          ObjectProvider<ChatMemoryArchiveReader> archiveReaderProvider) {
        this.redisRepository = redisRepository;
        this.archiveNotifier = archiveNotifier;
        this.archiveReaderProvider = archiveReaderProvider;
    }
    
    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        List<ChatMessage> fromRedis = redisRepository.getMessage(memoryId);
        if (fromRedis != null) {
            return fromRedis;
        }
        ChatMemoryArchiveReader reader = archiveReaderProvider.getIfAvailable();
        if (reader != null) {
            Optional<List<ChatMessage>> fromDb = reader.loadMessages(String.valueOf(memoryId));
            if (fromDb.isPresent()) {
                List<ChatMessage> restored = fromDb.get();
                redisRepository.save(memoryId, restored);
                return restored;
            }
        }
        return List.of();
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        // 更新redis中的数据
        redisRepository.save(memoryId, messages);

        // 投递到MQ中
        archiveNotifier.publishSnapshotAfterRedis(String.valueOf(memoryId), List.copyOf(messages));
    }

    @Override
    public void deleteMessages(Object memoryId) {
        redisRepository.delete(memoryId.toString());
    }
}
