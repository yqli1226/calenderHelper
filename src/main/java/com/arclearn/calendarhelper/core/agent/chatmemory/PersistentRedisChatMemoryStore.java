package com.arclearn.calendarhelper.core.agent.chatmemory;

import com.arclearn.calendarhelper.infrastructure.agentmemory.ChatMemoryArchiveNotifier;
import com.arclearn.calendarhelper.infrastructure.agentmemory.ChatMemoryArchiveReader;
import com.arclearn.calendarhelper.infrastructure.memory.repository.ChatMemoryRedisRepository;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageType;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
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
 * <p>
 * 可选 {@link ChatMemorySessionCompactor}：持久化前移除 tool 链，完整链见 {@code calendar:wm:trace:*}（见 {@code docs/02.1ReAct增强-Trace守门与工作区.md}）。
 * IM 单次 {@link com.arclearn.calendarhelper.core.agent.CalendarAgent#chat} 期间由 {@link ReactChatMemoryFlags} 与消息列表尾部结构（见 {@link #endsWithIncompleteToolRound(List)}）共同决定是否推迟压缩，避免 ReAct 中途丢失工具观测。
 */
@Component
public class PersistentRedisChatMemoryStore implements ChatMemoryStore {

    private final ChatMemoryRedisRepository redisRepository;
    private final ChatMemoryArchiveNotifier archiveNotifier;
    private final ObjectProvider<ChatMemoryArchiveReader> archiveReaderProvider;
    private final boolean compactToolMessages;

    /**
     * @param redisRepository       Redis 热层
     * @param archiveNotifier       Redis 写成功后投递 MQ（或空实现）
     * @param archiveReaderProvider 可选 MySQL 读回灌（无数据源时不注册 Bean）
     * @param compactToolMessages   持久化前是否剔除 tool 回包与仅含工具调用的 AiMessage（{@code app.chat-memory.compact-tool-messages}）
     */
    public PersistentRedisChatMemoryStore(ChatMemoryRedisRepository redisRepository,
                                          ChatMemoryArchiveNotifier archiveNotifier,
                                          ObjectProvider<ChatMemoryArchiveReader> archiveReaderProvider,
                                          @Value("${app.chat-memory.compact-tool-messages:true}") boolean compactToolMessages) {
        this.redisRepository = redisRepository;
        this.archiveNotifier = archiveNotifier;
        this.archiveReaderProvider = archiveReaderProvider;
        this.compactToolMessages = compactToolMessages;
    }

    /**
     * 当前列表是否仍处于「回合未闭合」状态（末尾为等待助手、工具执行中或 AI 仍请求工具），此时持久化不应剔除 tool 链。
     * <p>
     * 与 {@link ReactChatMemoryFlags} 互补：若 ChatMemoryStore 调用线程与 IM Worker 不同导致 ThreadLocal 不可见，仍可通过尾部结构推迟压缩。
     *
     * @param messages 待判断的会话消息列表，可为空
     * @return 若末尾表明 ReAct/工具轮次未完成则为 true
     */
    private static boolean endsWithIncompleteToolRound(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return false;
        }
        ChatMessage last = messages.get(messages.size() - 1);
        if (last == null) {
            return false;
        }
        return switch (last.type()) {
            case USER -> true;
            case TOOL_EXECUTION_RESULT -> true;
            case AI -> ((AiMessage) last).hasToolExecutionRequests();
            default -> false;
        };
    }

    /**
     * 是否在本次读/写路径上应用 tool 链压缩（IM ReAct 进行中或尾部结构表明回合未结束时为 false）。
     *
     * @param messages 当前读到的或待写入的完整消息列表
     * @return 为 true 时对列表做 {@link ChatMemorySessionCompactor#compactForPersistence} 后再持久化
     */
    private boolean shouldCompactPersistedSession(List<ChatMessage> messages) {
        if (!compactToolMessages) {
            return false;
        }
        if (ReactChatMemoryFlags.isImAgentReactInProgress()) {
            return false;
        }
        if (endsWithIncompleteToolRound(messages)) {
            return false;
        }
        return true;
    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        List<ChatMessage> fromRedis = redisRepository.getMessage(memoryId);
        if (fromRedis != null) {
            boolean compactNow = shouldCompactPersistedSession(fromRedis);
            List<ChatMessage> out = compactNow
                    ? ChatMemorySessionCompactor.compactForPersistence(fromRedis)
                    : ChatMemorySessionCompactor.sanitizeAssistantSummaryArtifacts(new ArrayList<>(fromRedis));
            boolean toolChainRemoved = compactNow && containsToolChain(fromRedis);
            boolean summaryNoiseReduced = countStructuredSummaryNoise(fromRedis) > countStructuredSummaryNoise(out);
            if (toolChainRemoved || summaryNoiseReduced) {
                redisRepository.save(memoryId, out);
                archiveNotifier.publishSnapshotAfterRedis(String.valueOf(memoryId), List.copyOf(out));
            }
            return out;
        }
        ChatMemoryArchiveReader reader = archiveReaderProvider.getIfAvailable();
        if (reader != null) {
            Optional<List<ChatMessage>> fromDb = reader.loadMessages(String.valueOf(memoryId));
            if (fromDb.isPresent()) {
                List<ChatMessage> restored = fromDb.get();
                List<ChatMessage> toStore = shouldCompactPersistedSession(restored)
                        ? ChatMemorySessionCompactor.compactForPersistence(restored)
                        : ChatMemorySessionCompactor.sanitizeAssistantSummaryArtifacts(new ArrayList<>(restored));
                redisRepository.save(memoryId, toStore);
                return toStore;
            }
        }
        return List.of();
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        boolean compactNow = shouldCompactPersistedSession(messages);
        List<ChatMessage> toStore = compactNow
                ? ChatMemorySessionCompactor.compactForPersistence(messages)
                : ChatMemorySessionCompactor.sanitizeAssistantSummaryArtifacts(new ArrayList<>(messages));
        redisRepository.save(memoryId, toStore);
        archiveNotifier.publishSnapshotAfterRedis(String.valueOf(memoryId), List.copyOf(toStore));
    }

    @Override
    public void deleteMessages(Object memoryId) {
        redisRepository.delete(memoryId.toString());
    }

    /**
     * 判断原始列表是否仍含 tool 链（需回写压缩结果并触发归档）。
     */
    private static boolean containsToolChain(List<ChatMessage> raw) {
        for (ChatMessage m : raw) {
            if (m == null) {
                continue;
            }
            if (m.type() == ChatMessageType.TOOL_EXECUTION_RESULT) {
                return true;
            }
            if (m.type() == ChatMessageType.AI) {
                AiMessage ai = (AiMessage) m;
                if (ai.hasToolExecutionRequests()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 统计列表中含「回合结构化摘要」或 CAL_TURN 痕迹的 AiMessage 条数，用于判断是否需回写净化后的会话。
     */
    private static int countStructuredSummaryNoise(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return 0;
        }
        int n = 0;
        for (ChatMessage m : messages) {
            if (m == null || m.type() != ChatMessageType.AI) {
                continue;
            }
            String t = ((AiMessage) m).text();
            if (t != null && (t.contains("回合结构化摘要") || t.contains("CAL_TURN_SUMMARY"))) {
                n++;
            }
        }
        return n;
    }
}
