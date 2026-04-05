package com.arclearn.calendarhelper.infrastructure.agentmemory;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent 会话记忆异步归档（RabbitMQ）配置。
 * <p>
 * 与 {@code docs/01.1agent记忆持久化实现.md} 一致：Redis 同步写，MySQL 经 MQ 可靠异步落库。
 */
@Data
@ConfigurationProperties(prefix = "app.agent-memory.mq")
public class AgentMemoryMqProperties {

    /**
     * 是否启用向 MQ 投递快照（需同时启用 {@code spring.rabbitmq.enabled} 并配置 Broker）。
     */
    private boolean enabled = false;

    /**
     * 直连交换机名称（持久化）。
     */
    private String exchange = "agent.memory.direct";

    /**
     * 归档队列名称（持久化）。
     */
    private String queue = "agent.chat.memory.archive";

    /**
     * 绑定路由键。
     */
    private String routingKey = "agent.chat.memory.archive";
}
