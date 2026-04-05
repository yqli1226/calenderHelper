package com.arclearn.calendarhelper.infrastructure.agentmemory;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageSerializer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 将快照投递至 RabbitMQ，由 {@link ChatMemoryArchiveListener} 可靠消费并写入 MySQL。
 */
@Component("rabbitChatMemoryArchiveNotifier")
@ConditionalOnProperty(prefix = "app.agent-memory.mq", name = "enabled", havingValue = "true")
@ConditionalOnBean(RabbitTemplate.class)
@RequiredArgsConstructor
@Slf4j
public class RabbitChatMemoryArchiveNotifier implements ChatMemoryArchiveNotifier {

    private final RabbitTemplate rabbitTemplate;
    private final AgentMemoryMqProperties properties;

    @Override
    public void publishSnapshotAfterRedis(String sessionId, List<ChatMessage> messages) {
        String messagesJson = ChatMessageSerializer.messagesToJson(messages);
        ChatMemorySnapshotPayload payload = new ChatMemorySnapshotPayload(
                sessionId,
                messagesJson,
                System.currentTimeMillis());
        try {
            rabbitTemplate.convertAndSend(
                    properties.getExchange(),
                    properties.getRoutingKey(),
                    payload);
        } catch (Exception e) {
            log.error("投递 Agent 会话快照到 MQ 失败 sessionId={}", sessionId, e);
        }
    }
}
