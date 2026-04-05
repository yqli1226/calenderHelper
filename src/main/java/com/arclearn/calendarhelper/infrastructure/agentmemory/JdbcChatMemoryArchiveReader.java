package com.arclearn.calendarhelper.infrastructure.agentmemory;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Optional;

/**
 * 使用 {@link JdbcTemplate} 读取 {@code chat_message_archive.content}，不依赖 MyBatis 是否启用。
 */
@Component
@ConditionalOnBean(JdbcTemplate.class)
@RequiredArgsConstructor
@Slf4j
public class JdbcChatMemoryArchiveReader implements ChatMemoryArchiveReader {

    private static final String SELECT_CONTENT =
            "SELECT content FROM chat_message_archive WHERE session_id = ?";

    private final JdbcTemplate jdbcTemplate;

    @Override
    public Optional<List<ChatMessage>> loadMessages(String sessionId) {
        try {
            String json = jdbcTemplate.queryForObject(SELECT_CONTENT, String.class, sessionId);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(ChatMessageDeserializer.messagesFromJson(json));
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        } catch (Exception e) {
            log.warn("从 MySQL 加载会话归档失败 sessionId={}", sessionId, e);
            return Optional.empty();
        }
    }
}
