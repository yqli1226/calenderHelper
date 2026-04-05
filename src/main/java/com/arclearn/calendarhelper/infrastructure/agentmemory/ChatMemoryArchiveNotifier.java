package com.arclearn.calendarhelper.infrastructure.agentmemory;

import dev.langchain4j.data.message.ChatMessage;

import java.util.List;

/**
 * 在 Redis 同步写入成功后，将会话快照投递到异步管道（MQ），最终由消费者写入 MySQL。
 * <p>
 * 无 MQ 或未启用时由空实现替代，不改变主链路。
 */
@FunctionalInterface
public interface ChatMemoryArchiveNotifier {

    /**
     * 在 Redis 已持久化当前消息列表后调用；实现类应快速返回（例如仅 publish 到 MQ）。
     *
     * @param sessionId LangChain {@code memoryId}，与飞书 {@code open_id} 一致
     * @param messages    当前窗口内完整消息列表副本（调用方已避免共享可变列表）
     */
    void publishSnapshotAfterRedis(String sessionId, List<ChatMessage> messages);
}
