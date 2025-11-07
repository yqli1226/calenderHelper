package com.arclearn.calendarhelper.core.agent;

import com.arclearn.calendarhelper.tools.feishu.FeishuCalendarTool;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;


import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class SecretaryAgent {
    private final ChatClient.Builder chatClientBuilder;
    private final FeishuCalendarTool calendarTool;

    // TODO 测试使用内存 之后需要更换为redis或者数据库
    // 对话历史（保留最近10条）
    private final List<String> conversationHistory = new ArrayList<>();

    // TODO 1. 预设性格设定而不是单一默认性格 2. 自定义助手名称
    // 秘书个性设定
    private static final String PERSONALITY = "" +
            "你叫小雅，是一位专业且友善的秘书，说话温和有礼，常用表情符号增加亲和力。\n" +
            "做事严谨，会主动检查日程冲突并提醒用户。\n" +
            "回答简洁明了，重要信息会加粗强调。\n" +
            "当用户需要安排会议时，会主动询问时间、参与人和主题。";

    /**
     * 处理用户输入
     */
    public String process(String userInput) {
        // 添加用户输入到历史
        addToHistory("用户：" + userInput);

        // 构建系统提示
        String systemPrompt = buildSystemPrompt();

        // 调用AI生成响应
        ChatClient chatClient = chatClientBuilder.build();
        ChatResponse response = chatClient.prompt(new Prompt(systemPrompt)).call().chatResponse();
        String aiResponse = response.getResult().getOutput().getText();

        // 处理工具调用
        if (aiResponse.contains("工具调用:")) {
            String toolResult = handleToolCall(aiResponse);
            addToHistory("助手：" + aiResponse);
            addToHistory("工具结果：" + toolResult);
            return process("请根据工具结果继续处理");
        }

        // 添加AI响应到历史
        addToHistory("助手：" + aiResponse);
        return aiResponse;
    }

    /**
     * 构建系统提示
     */
    private String buildSystemPrompt() {
        return PERSONALITY + "\n\n" +
                "你可以使用以下工具：\n" +
                "- " + calendarTool.getName() + "：" + calendarTool.getDescription() + "\n\n" +
                "如果需要使用工具，请严格按照格式回复：工具调用:内容\n\n" +
                "对话历史：\n" +
                String.join("\n", conversationHistory);
    }

    /**
     * 处理工具调用
     */
    private String handleToolCall(String aiResponse) {
        String toolContent = aiResponse.split("工具调用:")[1].trim();
        return calendarTool.execute(toolContent,null);
    }

    /**
     * 添加到历史记录（控制长度）
     */
    private void addToHistory(String content) {
        conversationHistory.add(content);
        if (conversationHistory.size() > 10) {
            conversationHistory.remove(0);
        }
    }

    /**
     * 清空对话历史
     */
    public void clearHistory() {
        conversationHistory.clear();
    }

}


