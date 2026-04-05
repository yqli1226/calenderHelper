package com.arclearn.calendarhelper.infrastructure.agentmemory;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 投递至 MQ 的会话快照消息体（JSON），由消费者写入 MySQL {@code chat_message_archive}。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatMemorySnapshotPayload {

    @JsonProperty("sessionId")
    private String sessionId;

    /**
     * LangChain4j {@link dev.langchain4j.data.message.ChatMessageSerializer#messagesToJson} 序列化结果。
     */
    @JsonProperty("messagesJson")
    private String messagesJson;

    /**
     * 投递时间（毫秒时间戳），便于排障与对账。
     */
    @JsonProperty("sentAtEpochMillis")
    private long sentAtEpochMillis;
}
