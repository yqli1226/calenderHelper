package com.arclearn.calendarhelper.core.agent.chatmemory;

/**
 * IM 链路单次 {@code calendarAgent.chat} 周期标记：为 true 时 {@link PersistentRedisChatMemoryStore}
 * **不**对会话做 tool 链压缩，避免 ReAct 中途读回已丢失工具观测而导致反复 list。
 * <p>
 * 由 {@link com.arclearn.calendarhelper.infrastructure.feishu.FeishuImAsyncChatWorker} 在调用模型前后成对置位/清除；
 * 其它入口不设置，默认为未激活（照常压缩）。
 */
public final class ReactChatMemoryFlags {

    private static final ThreadLocal<Boolean> IM_AGENT_REACT = new ThreadLocal<>();

    private ReactChatMemoryFlags() {
    }

    /**
     * 标记当前线程处于飞书 IM Agent ReAct 调用中（写入完整 tool 消息）。
     *
     * @param inProgress true 表示 chat 尚未结束，应推迟压缩
     */
    public static void setImAgentReactInProgress(boolean inProgress) {
        if (inProgress) {
            IM_AGENT_REACT.set(Boolean.TRUE);
        } else {
            IM_AGENT_REACT.remove();
        }
    }

    /**
     * @return true 表示处于 IM ReAct 中，持久化会话时不应剔除 tool 链
     */
    public static boolean isImAgentReactInProgress() {
        return Boolean.TRUE.equals(IM_AGENT_REACT.get());
    }
}
