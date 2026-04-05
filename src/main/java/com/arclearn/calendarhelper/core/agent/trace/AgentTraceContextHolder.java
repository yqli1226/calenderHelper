package com.arclearn.calendarhelper.core.agent.trace;

import com.arclearn.calendarhelper.infrastructure.feishu.ImTextChatTask;

import java.time.Instant;

/**
 * {@link AgentTraceContext} 的 ThreadLocal 持有者：与单次 {@link ImTextChatTask} 生命周期对齐。
 * <p>
 * 仅应在飞书 IM 异步 Worker 入口 {@code try} 之前调用 {@link #start}，在 {@code finally} 中调用 {@link #clear}。
 */
public final class AgentTraceContextHolder {

    private static final ThreadLocal<AgentTraceContext> CURRENT = new ThreadLocal<>();

    private AgentTraceContextHolder() {
    }

    /**
     * 为当前线程开启新的追踪上下文；若已存在则先移除再创建，避免串单。
     *
     * @param task                异步任务载荷
     * @param writeGuardEnabled   是否启用 delete/update 白名单守门
     */
    public static void start(ImTextChatTask task, boolean writeGuardEnabled) {
        if (CURRENT.get() != null) {
            CURRENT.remove();
        }
        CURRENT.set(new AgentTraceContext(
                task.traceId(),
                task.messageId(),
                task.openId(),
                writeGuardEnabled,
                Instant.now()));
    }

    /**
     * @return 当前线程上下文；非 IM 或未 start 时为 {@code null}
     */
    public static AgentTraceContext current() {
        return CURRENT.get();
    }

    /**
     * 移除当前线程上下文，防止线程池复用泄漏。
     */
    public static void clear() {
        CURRENT.remove();
    }
}
