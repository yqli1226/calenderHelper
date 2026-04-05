package com.arclearn.calendarhelper.core.agent.chatmemory;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;

import dev.langchain4j.data.message.ChatMessageType;

import java.util.ArrayList;
import java.util.List;

/**
 * 将写入 Redis / 归档的 LangChain 会话裁剪为「无 tool 链」形态：
 * 去掉 {@link dev.langchain4j.data.message.ToolExecutionResultMessage}；将仅含工具调用的 {@link AiMessage} 整条删除；
 * 对「正文 + 工具调用」共存的 {@link AiMessage} 只保留纯文本副本。
 * <p>
 * 完整工具链仍以工作区 {@code calendar:wm:trace:*} 为准（AgentOps）；本会话列表仅保留
 * {@link dev.langchain4j.data.message.SystemMessage}、{@link dev.langchain4j.data.message.UserMessage}、
 * 对用户可见的纯文本 {@link AiMessage}（模型最终自然语言答复等；不含回合级运维摘要，摘要仅在工作区 {@code calendar:wm:trace:*}）。
 */
public final class ChatMemorySessionCompactor {

    private ChatMemorySessionCompactor() {
    }

    /**
     * 生成持久化用的消息列表副本，不修改入参。
     *
     * @param messages LangChain 原始列表，可为 null
     * @return 裁剪后的新列表；null 输入返回空列表
     */
    public static List<ChatMessage> compactForPersistence(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }
        List<ChatMessage> out = new ArrayList<>(Math.max(4, messages.size()));
        for (ChatMessage m : messages) {
            if (m == null) {
                continue;
            }
            switch (m.type()) {
                case SYSTEM -> out.add(m);
                case USER -> out.add(m);
                case TOOL_EXECUTION_RESULT -> {
                    /* 工具回包进工作区，不进会话记忆 */
                }
                case AI -> out.addAll(compactAi((AiMessage) m));
                default -> out.add(m);
            }
        }
        return sanitizeAssistantSummaryArtifacts(out);
    }

    /**
     * 丢弃「整段仅为回合摘要」的 {@link AiMessage}；对其余纯文本助手消息去掉误带入的 {@code [回合结构化摘要]} 尾随块。
     * <p>
     * 带 {@code ToolExecutionRequests} 的消息原样保留（ReAct 中途结构由 tool 压缩逻辑负责）。
     *
     * @param messages 已做或未做 tool 链压缩的列表
     * @return 新列表；不修改入参
     */
    public static List<ChatMessage> sanitizeAssistantSummaryArtifacts(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }
        List<ChatMessage> result = new ArrayList<>(messages.size());
        for (ChatMessage m : messages) {
            if (m == null) {
                continue;
            }
            if (m.type() != ChatMessageType.AI) {
                result.add(m);
                continue;
            }
            AiMessage ai = (AiMessage) m;
            if (ai.hasToolExecutionRequests()) {
                result.add(ai);
                continue;
            }
            String t = ai.text();
            if (t == null) {
                continue;
            }
            if (TurnSummaryChatHygiene.isStructuredSummaryOnlyMessage(t)) {
                continue;
            }
            String cleaned = TurnSummaryChatHygiene.stripTrailingStructuredSummaryBlock(t);
            if (cleaned == null || cleaned.isBlank()) {
                continue;
            }
            result.add(AiMessage.from(cleaned));
        }
        return result;
    }

    private static List<ChatMessage> compactAi(AiMessage ai) {
        List<ChatMessage> chunk = new ArrayList<>(1);
        if (ai.hasToolExecutionRequests()) {
            String t = ai.text();
            if (t != null && !t.isBlank()) {
                String cleaned = TurnSummaryChatHygiene.stripTrailingStructuredSummaryBlock(t);
                if (!cleaned.isBlank()) {
                    chunk.add(AiMessage.from(cleaned));
                }
            }
            return chunk;
        }
        chunk.add(ai);
        return chunk;
    }
}
