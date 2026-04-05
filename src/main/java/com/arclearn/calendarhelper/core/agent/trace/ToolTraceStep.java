package com.arclearn.calendarhelper.core.agent.trace;

/**
 * 单次工具调用的轻量观测记录，写入 Redis 工作区快照与回合摘要。
 *
 * @param toolName       工具逻辑名，与 {@code FeishuCalendarTool} 一致
 * @param ok             调用是否成功（未抛异常）
 * @param durationMs     耗时（毫秒）
 * @param outcomePreview 结果或错误文字截断预览，便于排障与 AgentOps
 */
public record ToolTraceStep(String toolName, boolean ok, long durationMs, String outcomePreview) {
}
