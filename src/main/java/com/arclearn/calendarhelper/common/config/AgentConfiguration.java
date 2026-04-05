package com.arclearn.calendarhelper.common.config;

import com.arclearn.calendarhelper.core.agent.CalendarAgent;
import com.arclearn.calendarhelper.core.agent.chatmemory.PersistentRedisChatMemoryStore;
import com.arclearn.calendarhelper.tools.feishu.FeishuCalendarTool;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * LangChain4j Agent 装配：对话模型、工具与基于 Redis 的窗口记忆（多实例一致）。
 * <p>
 * Redis 为热层；MySQL 归档与 MQ 见 {@code docs/01.1agent记忆持久化实现.md}；键前缀见 {@code docs/Redis键前缀管理.md}。
 * <p>
 * 工具调用步数：LangChain4j {@code 0.36.x} 在 {@code DefaultAiServices} 内 hardcode {@code MAX_SEQUENTIAL_TOOL_EXECUTIONS=100}，
 * {@link ReactAgentProperties#getMaxSequentialToolInvocations()} 仅作文档与升级后接线预置。
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(ReactAgentProperties.class)
public class AgentConfiguration {

    private final ReactAgentProperties reactAgentProperties;

    public AgentConfiguration(ReactAgentProperties reactAgentProperties) {
        this.reactAgentProperties = reactAgentProperties;
    }

    /**
     * 启动时记录 ReAct 期望步数（实际以 LangChain4j 版本为准）。
     */
    @PostConstruct
    void logReactAgentExpectations() {
        log.info("react_agent_config maxSequentialToolInvocationsConfigured={} (LC4j036InternalHardLimit=100)",
                reactAgentProperties.getMaxSequentialToolInvocations());
    }

//    // 1. 配置chatModel（连接Ollama Docker）
//    @Bean
//    public ChatLanguageModel ollamaChatModel() {
//        return OllamaChatModel.builder()
//                .baseUrl("http://localhost:11434")
//                .modelName("qwen:14b")
//                .temperature(0.0)
//                .timeout(Duration.ofSeconds(60))
//                .build();
//    }

    // 2. 配置记忆 基于DB实现，缓存到redis中
    @Bean
    public ChatMemoryProvider chatMemoryProvider(
            PersistentRedisChatMemoryStore chatMemoryStore,
            @Value("${app.chat-memory.max-messages:10}") int maxMessages) {
        return memoryId -> MessageWindowChatMemory.builder()
                .id(memoryId)
                .maxMessages(maxMessages)
                .chatMemoryStore(chatMemoryStore)
                .build();
    }

    /**
     * 装配 {@link CalendarAgent}：绑定聊天模型、飞书日历工具与上述记忆提供者。
     *
     * @param chatModel           由 LangChain4j starter 提供的聊天模型
     * @param feishuCalendarTool  飞书日历 {@code @Tool} 集
     * @param chatMemoryProvider  会话记忆（Redis）
     * @return 可用于 IM 链路的 Agent 代理
     */
    @Bean
    public CalendarAgent calendarAgent(ChatLanguageModel chatModel,
                                       FeishuCalendarTool feishuCalendarTool,
                                       ChatMemoryProvider chatMemoryProvider) {
        return AiServices.builder(CalendarAgent.class)
                .chatLanguageModel(chatModel)
                .tools(feishuCalendarTool)
                .chatMemoryProvider(chatMemoryProvider)
                .build();
    }
}
