package com.arclearn.calendarhelper.infrastructure.feishu;

/**
 * 异步执行的飞书文本对话任务载荷（不持有 SDK 事件对象，避免序列化与线程隐患）。
 *
 * @param traceId   本次处理链路 ID，用于日志串联
 * @param openId    发送者 open_id
 * @param chatId    会话 chat_id
 * @param messageId 消息 message_id（去重键）
 * @param chatType  会话类型，如 p2p
 * @param userInput 用户解析后的纯文本
 */
public record ImTextChatTask(
        String traceId,
        String openId,
        String chatId,
        String messageId,
        String chatType,
        String userInput) {
}
