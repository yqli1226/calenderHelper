package com.arclearn.calendarhelper.infrastructure.feishu;

import com.lark.oapi.service.im.v1.model.P2MessageReceiveV1;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import java.util.Map;
import java.util.UUID;
import org.springframework.core.task.TaskRejectedException;

import java.util.concurrent.TimeUnit;


/**
 * 飞书 IM 消息入口：长连接回调内尽快返回，文本对话交由 {@link FeishuImAsyncChatWorker} 异步执行。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class FeishuMessageHandler {

    private final FeishuImAsyncChatWorker feishuImAsyncChatWorker;
    private final FeishuMessageNotifier feishuMessageNotifier;
    private final Gson gson = new Gson();

    /**
     * 简单内存去重（生产环境建议用 Redis）
     */
    private final Cache<String, Boolean> processedMessages = CacheBuilder.newBuilder()
            .expireAfterWrite(1, TimeUnit.MINUTES)
            .build();

    /**
     * 处理私聊或群聊文本消息：去重、解析后投递异步任务并立即返回。
     *
     * @param event 飞书消息事件
     */
    public void handleTextMessage(P2MessageReceiveV1 event) {
        String openId = event.getEvent().getSender().getSenderId().getOpenId();
        String chatId = event.getEvent().getMessage().getChatId();
        String messageId = event.getEvent().getMessage().getMessageId();
        String chatType = event.getEvent().getMessage().getChatType();

        if (processedMessages.getIfPresent(messageId) != null) {
            log.warn("im_msg_duplicate_skip messageId={}", messageId);
            return;
        }

        String userInput = parseContent(event.getEvent().getMessage().getContent());
        if (userInput == null) {
            return;
        }

        processedMessages.put(messageId, true);

        String traceId = UUID.randomUUID().toString().replace("-", "");
        log.info("im_text_enqueue traceId={} openId={} messageId={} textLen={}",
                traceId, openId, messageId, userInput.length());

        ImTextChatTask task = new ImTextChatTask(traceId, openId, chatId, messageId, chatType, userInput);
        try {
            feishuImAsyncChatWorker.processTextMessageAsync(task);
        } catch (TaskRejectedException e) {
            log.error("im_async_rejected traceId={} messageId={}", traceId, messageId, e);
            feishuMessageNotifier.sendAssistantReply(
                    chatType, chatId, messageId, "当前接待繁忙，请稍后再试。", userInput);
        }
    }

    /**
     * 解析飞书文本消息的 content JSON。
     *
     * @param rawContent 原始 content
     * @return text 字段或 null
     */
    private String parseContent(String rawContent) {
        try {
            Map<String, String> map = gson.fromJson(rawContent, new TypeToken<Map<String, String>>() {}.getType());
            return map.get("text");
        } catch (Exception e) {
            log.error("im_parse_content_fail raw={}", rawContent);
            return null;
        }
    }

    /**
     * 处理非文本消息的引导逻辑（轻量，仍在同步路径执行）。
     *
     * @param event 飞书消息事件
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
        log.info("im_nontext openId={} msgType={}", openId, msgType);

        String hintText = switch (msgType) {
            case "image" -> "📸 收到一张图片。目前我主要处理文字指令，图片识别功能正在研发中。";
            case "audio" -> "🎤 收到一段语音。由于环境限制，建议您先发送文字指令。";
            case "file" -> "📂 收到一个文件。目前我暂不支持处理文件附件。";
            default -> "⚠️ 收到不支持的消息类型。您可以试着说：‘查看今天日程’。";
        };
        String jsonReply = feishuMessageNotifier.wrapPlainTextForLark(hintText);
        feishuMessageNotifier.sendRawJsonContent(chatType, chatId, messageId, jsonReply);
    }
}
