package com.arclearn.calendarhelper.common.config;

import com.arclearn.calendarhelper.core.agent.CalendarAgent;
import com.arclearn.calendarhelper.tools.feishu.FeishuCalendarTool;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class AgentConfiguration {
    // TODO: 之后考虑多模型多参数的装配问题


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
    public ChatMemoryProvider chatMemoryProvider() {
        return memoryId -> MessageWindowChatMemory.builder()
                .id(memoryId)
                .maxMessages(10)
                // .chatMemoryStore(persistentStore) // 冒烟阶段可以先不加 Store，只在内存中
                .build();
    }

    // 3. 核心装配：CalendarAgent 实例
    @Bean
    public CalendarAgent calendarAgent(ChatLanguageModel chatModel,
                                       FeishuCalendarTool feishuCalendarTool) {
        return AiServices.builder(CalendarAgent.class)
                .chatLanguageModel(chatModel)
                .tools(feishuCalendarTool)
                .chatMemoryProvider(chatMemoryProvider())
                .build();
    }
}
