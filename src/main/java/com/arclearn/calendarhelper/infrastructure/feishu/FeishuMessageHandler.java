package com.arclearn.calendarhelper.infrastructure.feishu;

import com.arclearn.calendarhelper.core.agent.CalendarAgent;
import com.arclearn.calendarhelper.infrastructure.feishu.context.LarkContextHolder;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.lark.oapi.Client;
import com.lark.oapi.service.im.v1.enums.MsgTypeEnum;
import com.lark.oapi.service.im.v1.enums.ReceiveIdTypeEnum;
import com.lark.oapi.service.im.v1.model.*;
import dev.langchain4j.service.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * TODO
 * 多重消息回复问题
 * 解决方案：在冒烟阶段可以先忽略。但在正式开发时，我们需要在 FeishuMessageHandler 中增加一个简单的 Redis 幂等去重（根据 message_id 判断是否处理过）。
 */

@Component
@Slf4j
@RequiredArgsConstructor
public class FeishuMessageHandler {

    private final CalendarAgent calendarAgent;
    private final Client larkApiClient;
    private final Gson gson = new Gson();

    // 简单内存去重（生产环境建议用 Redis）
    private final Cache<String, Boolean> processedMessages = CacheBuilder.newBuilder()
            .expireAfterWrite(1, TimeUnit.MINUTES)
            .build();

    /**
     * 处理私聊或群聊文本消息的主入口
     */
    public void handleTextMessage(P2MessageReceiveV1 event) {
        String openId = event.getEvent().getSender().getSenderId().getOpenId();
        String chatId = event.getEvent().getMessage().getChatId();
        String messageId = event.getEvent().getMessage().getMessageId();
        String chatType = event.getEvent().getMessage().getChatType();
        // 如果消息已处理过，直接跳过
        if (processedMessages.getIfPresent(messageId) != null) {
            log.warn("收到重复消息，跳过处理: {}", messageId);
            return;
        }
        processedMessages.put(messageId, true);

        // 1. 解析消息文本
        String userInput = parseContent(event.getEvent().getMessage().getContent());
        if (userInput == null) return;

        log.info("收到来自用户 {} 的消息: {}", openId, userInput);

        // 2. 调用 Agent 大脑
        String aiReply;
        try {
            LarkContextHolder.setOpenId(openId);
            Result<String> agentResult = calendarAgent.chat(openId, userInput, LocalDateTime.now().toString());
            aiReply = agentResult.content();
        } catch (Exception e) {
            log.error("Agent 处理失败", e);
            aiReply = "AI 助手暂时不可用，请稍后再试。";
        } finally {
            LarkContextHolder.clear();
        }

        // 3. 构建并发送回复
        String formattedReply = formatLarkReply(aiReply, userInput);
        sendResponse(chatType, chatId, messageId, formattedReply);
    }

    /**
     * 解析飞书消息内容
     * @param rawContent
     * @return
     */
    private String parseContent(String rawContent) {
        try {
            Map<String, String> map = gson.fromJson(rawContent, new TypeToken<Map<String, String>>() {}.getType());
            return map.get("text");
        } catch (Exception e) {
            log.error("解析飞书消息内容失败: {}", rawContent);
            return null;
        }
    }

    private void sendResponse(String chatType, String chatId, String messageId, String content) {
        try {
            if ("p2p".equals(chatType)) {
                // 私聊直接发新消息
                larkApiClient.im().message().create(CreateMessageReq.newBuilder()
                        .receiveIdType(ReceiveIdTypeEnum.CHAT_ID.getValue())
                        .createMessageReqBody(CreateMessageReqBody.newBuilder()
                                .receiveId(chatId)
                                .msgType(MsgTypeEnum.MSG_TYPE_TEXT.getValue())
                                .content(content)
                                .build())
                        .build());
            } else {
                // 群聊回复特定消息
                larkApiClient.im().message().reply(ReplyMessageReq.newBuilder()
                        .messageId(messageId)
                        .replyMessageReqBody(ReplyMessageReqBody.newBuilder()
                                .content(content)
                                .msgType("text")
                                .build())
                        .build());
            }
        } catch (Exception e) {
            log.error("回复飞书消息失败", e);
        }
    }

    /**
     * 建构回复格式
     * @param aiReply
     * @param userInput
     * @return
     */
    private String formatLarkReply(String aiReply, String userInput) {
        String text = "【AI 回复】：" + aiReply + "\n----------------\n【用户指令】：" + userInput;
        return String.format("{\"text\": \"%s\"}", escape(text));
    }

    /**
     * 处理特殊符号转置
     * @param content
     * @return
     */
    private String escape(String content) {
        if (content == null) {
            return "";
        }
        return content.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\f", "\\f")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }


}
