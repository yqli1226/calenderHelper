package com.arclearn.calendarhelper.core.agent.chatmemory;

/**
 * 回合级结构化摘要仅应出现在工作区快照 {@code calendar:wm:trace:*}；从助手正文中移除误粘贴进会话渠道的尾随块。
 * <p>
 * 与「任意内容过滤」不同：只识别以 {@code [回合结构化摘要]} 为锚点的后缀，避免飞书用户看到与快照重复的技术 JSON。
 */
public final class TurnSummaryChatHygiene {

    private TurnSummaryChatHygiene() {
    }

    /**
     * 去除从首个 {@code [回合结构化摘要]} 起的后缀（含该标记及之后全文），并 trim 尾部空白。
     *
     * @param text 模型或历史中出现的助手正文，可为 null
     * @return 去除后的正文；null 入参返回 null；若仅含摘要块则返回空串
     */
    public static String stripTrailingStructuredSummaryBlock(String text) {
        if (text == null) {
            return null;
        }
        int idx = text.indexOf("[回合结构化摘要]");
        if (idx < 0) {
            return text;
        }
        return text.substring(0, idx).stripTrailing();
    }

    /**
     * 是否整段仅为历史「摘要 AiMessage」形态（无用户可见自然语言）。
     *
     * @param text 助手文本
     * @return true 表示可整段丢弃、不进入模型上下文
     */
    public static boolean isStructuredSummaryOnlyMessage(String text) {
        if (text == null) {
            return false;
        }
        String s = text.strip();
        return s.startsWith("[回合结构化摘要]");
    }
}
