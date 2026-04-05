-- =============================================================================
-- Agent 会话记忆归档表（一次性建表）
-- 与 MyBatis-Plus 实体 com.arclearn.calendarhelper.infrastructure.memory.po.ChatMessageArchivePO 对齐
-- 说明见 docs/01.1agent记忆持久化实现.md
-- =============================================================================

CREATE TABLE IF NOT EXISTS chat_message_archive (
    session_id   VARCHAR(128)  NOT NULL COMMENT 'LangChain memoryId，IM 场景为飞书 open_id',
    content      LONGTEXT      NOT NULL COMMENT 'LangChain4j ChatMessage 列表 JSON（ChatMessageSerializer）',
    update_time  DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后更新时间',
    PRIMARY KEY (session_id),
    KEY idx_chat_message_archive_update_time (update_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Agent 会话快照归档（权威持久化，Redis 为热层）';
