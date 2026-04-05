package com.arclearn.calendarhelper.infrastructure.agentmemory;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.LocalDateTime;

/**
 * 消费 MQ 中的会话快照并 UPSERT 至 {@code chat_message_archive}。
 * <p>
 * 需同时启用 {@code app.agent-memory.mq.enabled}、取消对 {@code RabbitAutoConfiguration} 的排除并配置 {@code spring.rabbitmq.*}，以及数据源（去掉主类对 DataSource 的排除并配置 JDBC）。
 */
@Component
@ConditionalOnProperty(prefix = "app.agent-memory.mq", name = "enabled", havingValue = "true")
@ConditionalOnBean({RabbitTemplate.class, DataSource.class, JdbcTemplate.class})
@RequiredArgsConstructor
@Slf4j
public class ChatMemoryArchiveListener {

    private static final String UPSERT = """
            INSERT INTO chat_message_archive (session_id, content, update_time)
            VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE content = VALUES(content), update_time = VALUES(update_time)
            """;

    private final JdbcTemplate jdbcTemplate;

    /**
     * 幂等 UPSERT：同一 session_id 多次投递以最新内容为准。
     *
     * @param payload MQ 消息体
     */
    @RabbitListener(queues = "${app.agent-memory.mq.queue:agent.chat.memory.archive}")
    public void onSnapshot(ChatMemorySnapshotPayload payload) {
        if (payload == null || payload.getSessionId() == null || payload.getSessionId().isBlank()) {
            log.warn("忽略无效的会话快照消息: {}", payload);
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update(
                UPSERT,
                payload.getSessionId(),
                payload.getMessagesJson(),
                Timestamp.valueOf(now));
        log.debug("会话快照已落库 sessionId={}", payload.getSessionId());
    }
}
