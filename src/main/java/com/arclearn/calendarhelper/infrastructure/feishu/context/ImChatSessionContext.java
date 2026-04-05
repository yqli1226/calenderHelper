package com.arclearn.calendarhelper.infrastructure.feishu.context;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单次 IM 异步对话（对应一条用户消息）的旁路上下文：为工具进度提示等提供 chat 维度的元数据，与 {@link AgentTraceContext} 解耦。
 */
public final class ImChatSessionContext {

    private final String chatType;
    private final String chatId;
    private final String messageId;
    private final String traceId;
    private final Set<String> toolProgressSentOnce = ConcurrentHashMap.newKeySet();

    /**
     * @param chatType  会话类型，如 p2p
     * @param chatId    chat_id
     * @param messageId 用户消息 message_id
     * @param traceId   本轮链路 traceId（MDC）
     */
    public ImChatSessionContext(String chatType, String chatId, String messageId, String traceId) {
        this.chatType = chatType;
        this.chatId = chatId;
        this.messageId = messageId;
        this.traceId = traceId;
    }

    public String chatType() {
        return chatType;
    }

    public String chatId() {
        return chatId;
    }

    public String messageId() {
        return messageId;
    }

    public String traceId() {
        return traceId;
    }

    /**
     * 将某工具名标记为「本轮已发过进度提示」；若此前未发过则返回 true。
     *
     * @param toolName LangChain4j 工具逻辑名
     * @return 当且仅当首次登记该 toolName 时返回 true
     */
    public boolean markToolProgressIfFirstTime(String toolName) {
        if (toolName == null || toolName.isBlank()) {
            return false;
        }
        return toolProgressSentOnce.add(toolName);
    }
}
