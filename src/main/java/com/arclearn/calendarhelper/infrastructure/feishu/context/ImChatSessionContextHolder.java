package com.arclearn.calendarhelper.infrastructure.feishu.context;

/**
 * 绑定在 IM 异步 Worker 线程上的 {@link ImChatSessionContext}，供日历工具层发送用户可见进度时读取会话信息。
 */
public final class ImChatSessionContextHolder {

    private static final ThreadLocal<ImChatSessionContext> HOLDER = new ThreadLocal<>();

    private ImChatSessionContextHolder() {
    }

    /**
     * 绑定当前线程的会话上下文（应在获取 per-openId 锁之后、调用 Agent 之前设置）。
     *
     * @param ctx 会话上下文，允许为 null 表示清空
     */
    public static void set(ImChatSessionContext ctx) {
        if (ctx == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(ctx);
        }
    }

    /**
     * @return 当前线程上下文；非 IM 链路或未设置时为 null
     */
    public static ImChatSessionContext current() {
        return HOLDER.get();
    }

    /**
     * 移除线程绑定，避免线程池复用泄漏。
     */
    public static void clear() {
        HOLDER.remove();
    }
}
