package com.arclearn.calendarhelper.infrastructure.feishu;

import com.arclearn.calendarhelper.application.calendar.CalendarQueryException;
import com.arclearn.calendarhelper.core.agent.CalendarAgent;
import com.arclearn.calendarhelper.infrastructure.feishu.context.LarkContextHolder;
import com.arclearn.calendarhelper.web.service.UserTokenService;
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


@Component
@Slf4j
@RequiredArgsConstructor
public class FeishuMessageHandler {

    private final CalendarAgent calendarAgent;
    private final Client larkApiClient;
    private final FeishuUserInteractionHandler feishuUserInteractionHandler;
    private final UserTokenService userTokenService;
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
            // 先做一次令牌可用性校验：若 Redis 清空/refresh 失效，直接触发授权引导卡片
            userTokenService.getValidAccessToken(openId);
            LarkContextHolder.setOpenId(openId);
            Result<String> agentResult = calendarAgent.chat(openId, userInput, LocalDateTime.now().toString());
            aiReply = agentResult.content();
        } catch (CalendarQueryException e) {
            log.warn("日历工具业务提示: {}", e.getMessage());
            if (needReAuth(e.getMessage())) {
                feishuUserInteractionHandler.sendActivationCard(openId);
                aiReply = "检测到您的飞书授权已失效，已为您推送【立即激活】授权卡片，请点击完成授权后继续。";
            } else {
                aiReply = e.getMessage();
            }
        } catch (Exception e) {
            Throwable cause = e.getCause();
            if (cause instanceof CalendarQueryException) {
                String msg = cause.getMessage();
                if (needReAuth(msg)) {
                    feishuUserInteractionHandler.sendActivationCard(openId);
                    aiReply = "检测到您的飞书授权已失效，已为您推送【立即激活】授权卡片，请点击完成授权后继续。";
                } else {
                    aiReply = msg;
                }
            } else if (needReAuth(e.getMessage())) {
                feishuUserInteractionHandler.sendActivationCard(openId);
                aiReply = "检测到您的飞书授权已失效，已为您推送【立即激活】授权卡片，请点击完成授权后继续。";
            } else {
                log.error("Agent 处理失败", e);
                aiReply = "AI 助手暂时不可用，请稍后再试。";
            }
        } finally {
            LarkContextHolder.clear();
        }

        // 3. 构建并发送回复
        String formattedReply = formatLarkReply(aiReply, userInput);
        sendResponse(chatType, chatId, messageId, formattedReply);
    }

    /**
     * 解析飞书消息内容
     * @param rawContent 原始消息内容
     * @return String 解析后的文本内容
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
     * @param aiReply AI 回复内容
     * @param userInput 用户指令
     * @return 包装成JSON内容的回复内容
     */
    private String formatLarkReply(String aiReply, String userInput) {
        String text = "【AI 回复】：" + aiReply + "\n----------------\n【用户指令】：" + userInput;
        return String.format("{\"text\": \"%s\"}", escape(text));
    }

    /**
     * 处理特殊符号转置
     * @param content 待转置内容
     * @return 转置后的内容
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

    /**
     * 判断异常信息是否属于「需要重新授权」场景。
     *
     * @param message 异常文案
     * @return true 表示应触发授权引导
     */
    private boolean needReAuth(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        return message.contains("重新进行飞书授权")
                || message.contains("先完成授权")
                || message.contains("登录状态已过期")
                || message.contains("上下文缺失");
    }


    /**
     * 处理非文本消息的引导逻辑
     */
    public  void handleNonTextMessage(P2MessageReceiveV1 event) {
        String msgType = event.getEvent().getMessage().getMessageType();
        String openId = event.getEvent().getSender().getSenderId().getOpenId();
        String chatId = event.getEvent().getMessage().getChatId();
        String messageId = event.getEvent().getMessage().getMessageId();
        String chatType = event.getEvent().getMessage().getChatType();
        log.info("收到用户 {} 的非文本消息，类型为: {}", openId, msgType);

        String hintText = switch (msgType) {
            case "image" -> "📸 收到一张图片。目前我主要处理文字指令，图片识别功能正在研发中。";
            case "audio" -> "🎤 收到一段语音。由于环境限制，建议您先发送文字指令。";
            case "file"  -> "📂 收到一个文件。目前我暂不支持处理文件附件。";
            default      -> "⚠️ 收到不支持的消息类型。您可以试着说：‘查看今天日程’。";
        };
        String jsonReply = String.format("{\"text\": \"%s\"}", escape(hintText));
        // 使用之前的 feishuUserInteractionHandler 或独立的发送工具推送这条提示
        sendResponse(chatType, chatId, messageId, jsonReply);
    }


}
