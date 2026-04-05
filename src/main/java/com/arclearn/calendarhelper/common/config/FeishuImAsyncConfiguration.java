package com.arclearn.calendarhelper.common.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 飞书 IM 异步执行器：与 {@link org.springframework.scheduling.annotation.Async} 配合，
 * 在 {@code feishuImExecutor} 上执行 Agent 与工具调用。
 */
@Configuration
@EnableConfigurationProperties({FeishuImAsyncProperties.class, FeishuImUxProperties.class})
@RequiredArgsConstructor
public class FeishuImAsyncConfiguration {

    private final FeishuImAsyncProperties properties;

    /**
     * 专用于飞书 IM 文本消息的线程池，队列有界，拒绝策略为中止并抛异常（由调用方记录）。
     *
     * @return 供 {@code @Async("feishuImExecutor")} 使用的 {@link Executor}
     */
    @Bean(name = "feishuImExecutor")
    public Executor feishuImExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getCorePoolSize());
        executor.setMaxPoolSize(properties.getMaxPoolSize());
        executor.setQueueCapacity(properties.getQueueCapacity());
        executor.setThreadNamePrefix(properties.getThreadNamePrefix());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
