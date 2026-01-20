package com.arclearn.calendarhelper.core.domain.event;

import dev.langchain4j.data.message.ChatMessage;
import lombok.Getter;

import java.util.List;

/**
 * 聊天消息备份事件
 * 用户交互WM消息存储
 *
 */
@Getter
public class ChatMessageBackupEvent {
    private final String sessionId;
    private final List<ChatMessage> messages;

    public ChatMessageBackupEvent(Object memoryId, List<ChatMessage> messages) {
        this.sessionId = String.valueOf(memoryId);
        // 注意：这里传递副本来规避多线程环境下 LangChain4j 修改原 List 导致并发问题
        this.messages = List.copyOf(messages);
    }
}
