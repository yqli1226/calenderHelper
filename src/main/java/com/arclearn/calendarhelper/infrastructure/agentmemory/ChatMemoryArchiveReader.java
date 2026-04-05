package com.arclearn.calendarhelper.infrastructure.agentmemory;

import dev.langchain4j.data.message.ChatMessage;

import java.util.List;
import java.util.Optional;

/**
 * 从 MySQL 读取会话快照（Redis 未命中或已过期时用于回填热层）。
 */
@FunctionalInterface
public interface ChatMemoryArchiveReader {

    /**
     * 按会话 id 读取归档中的消息 JSON 并反序列化。
     *
     * @param sessionId 与 LangChain {@code memoryId} 一致
     * @return 有归档且解析成功时返回消息列表，否则 empty
     */
    Optional<List<ChatMessage>> loadMessages(String sessionId);
}
