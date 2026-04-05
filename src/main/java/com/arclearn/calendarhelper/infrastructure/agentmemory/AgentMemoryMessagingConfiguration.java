package com.arclearn.calendarhelper.infrastructure.agentmemory;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Agent 记忆 MQ：交换机/队列声明及 Rabbit 版 {@link ChatMemoryArchiveNotifier}；
 * 未启用时由 {@link #noopChatMemoryArchiveNotifier()} 提供空实现。
 */
@Configuration
@EnableConfigurationProperties(AgentMemoryMqProperties.class)
public class AgentMemoryMessagingConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "app.agent-memory.mq", name = "enabled", havingValue = "true")
    @ConditionalOnBean(RabbitTemplate.class)
    public DirectExchange agentMemoryDirectExchange(AgentMemoryMqProperties properties) {
        return new DirectExchange(properties.getExchange(), true, false);
    }

    @Bean
    @ConditionalOnProperty(prefix = "app.agent-memory.mq", name = "enabled", havingValue = "true")
    @ConditionalOnBean(RabbitTemplate.class)
    public Queue agentChatMemoryArchiveQueue(AgentMemoryMqProperties properties) {
        return new Queue(properties.getQueue(), true);
    }

    @Bean
    @ConditionalOnProperty(prefix = "app.agent-memory.mq", name = "enabled", havingValue = "true")
    @ConditionalOnBean(RabbitTemplate.class)
    public Binding agentChatMemoryArchiveBinding(Queue agentChatMemoryArchiveQueue,
                                                 DirectExchange agentMemoryDirectExchange,
                                                 AgentMemoryMqProperties properties) {
        return BindingBuilder.bind(agentChatMemoryArchiveQueue)
                .to(agentMemoryDirectExchange)
                .with(properties.getRoutingKey());
    }

    @Bean
    @ConditionalOnMissingBean(ChatMemoryArchiveNotifier.class)
    public ChatMemoryArchiveNotifier noopChatMemoryArchiveNotifier() {
        return (sessionId, messages) -> {
        };
    }
}
