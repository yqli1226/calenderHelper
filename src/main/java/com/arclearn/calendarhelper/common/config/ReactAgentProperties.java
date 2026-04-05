package com.arclearn.calendarhelper.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * ReAct / Agent 运行时参数占位与说明。
 * <p>
 * 当前工程使用 LangChain4j {@code 0.36.2}：连续工具调用次数在
 * {@code dev.langchain4j.service.DefaultAiServices} 内由常量 {@code MAX_SEQUENTIAL_TOOL_EXECUTIONS}（100）限制，
 * <strong>无法</strong>通过 {@code AiServices.builder} 注入；此处配置便于文档化期望值，
 * 升级 LangChain4j 至支持 {@code maxSequentialToolsInvocations} 的版本后可在此类接线。
 */
@Data
@ConfigurationProperties(prefix = "app.react")
public class ReactAgentProperties {

    /**
     * 期望的单次用户消息内「LLM–工具」循环上限（与文档 CP-2 对齐）；当前版本仅供参考。
     */
    private int maxSequentialToolInvocations = 15;

    /**
     * 是否对 {@code deleteEvent} / {@code deleteEventsBatch} / {@code updateEvent} / {@code updateEventsBatch} 启用「先 list/get 再写」的 event_id 白名单守门（IM 链路）。
     */
    private boolean writeGuardEnabled = true;

    /**
     * 工具链工作区 Redis 快照 TTL（小时），与 {@link com.arclearn.calendarhelper.infrastructure.memory.repository.AgentTraceRedisRepository} 对齐。
     */
    private int traceTtlHours = 24;

}
