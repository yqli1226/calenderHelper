package com.arclearn.calendarhelper.infrastructure.feishu;

import com.lark.oapi.Client;
import com.lark.oapi.core.response.RawResponse;
import com.lark.oapi.core.token.AccessTokenType;
import com.lark.oapi.service.im.v1.enums.MsgTypeEnum;
import com.lark.oapi.service.im.v1.enums.ReceiveIdTypeEnum;
import com.lark.oapi.service.im.v1.model.CreateMessageReq;
import com.lark.oapi.service.im.v1.model.CreateMessageReqBody;
import com.lark.oapi.service.im.v1.model.ReplyMessageReq;
import com.lark.oapi.service.im.v1.model.ReplyMessageReqBody;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 向飞书会话发送助手回复或触发授权引导，供同步与异步 IM 链路复用。
 * <p>
 * 助手主结论使用 {@code interactive} 卡片（Markdown 正文）；短时进度句仍使用 {@code text}。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class FeishuMessageNotifier {

    private final Client larkApiClient;
    private final FeishuUserInteractionHandler feishuUserInteractionHandler;

    /**
     * 推送授权激活卡片（与 Handler 中 needReAuth 分支一致）。
     *
     * @param openId 用户 open_id
     */
    public void notifyReauthNeeded(String openId) {
        feishuUserInteractionHandler.sendActivationCard(openId);
    }

    /**
     * 将助手自然语言回复以飞书 **交互卡片**（{@code msg_type=interactive}，schema 2.0）发出，正文为卡片内 Markdown，便于 **加粗**、列表等渲染。
     * 短进度句仍请使用 {@link #sendShortImText}（纯文本）。
     *
     * @param chatType  会话类型，如 p2p
     * @param chatId    chat_id
     * @param messageId 被回复的消息 id（群聊 reply 用）
     * @param aiReply   模型回复正文（可为 null）
     * @param userInput 用户本轮原文，写入卡片顶部弱提示；可为 null
     */
    public void sendAssistantReply(String chatType, String chatId, String messageId,
                                   String aiReply, String userInput) {
        String cardContent = FeishuAssistantReplyCardBuilder.buildInteractiveContentJson(aiReply, userInput);
        try {
            if ("p2p".equals(chatType)) {
                larkApiClient.im().message().create(CreateMessageReq.newBuilder()
                        .receiveIdType(ReceiveIdTypeEnum.CHAT_ID.getValue())
                        .createMessageReqBody(CreateMessageReqBody.newBuilder()
                                .receiveId(chatId)
                                .msgType("interactive")
                                .content(cardContent)
                                .build())
                        .build());
            } else {
                larkApiClient.im().message().reply(ReplyMessageReq.newBuilder()
                        .messageId(messageId)
                        .replyMessageReqBody(ReplyMessageReqBody.newBuilder()
                                .content(cardContent)
                                .msgType("interactive")
                                .build())
                        .build());
            }
        } catch (Exception e) {
            log.error("im_reply_send_fail messageId={}", messageId, e);
        }
    }

    /**
     * 将用户可见文本包装为飞书 text 消息的 JSON content。
     *
     * @param rawContent 单段文本
     * @return JSON 字符串体，如 {@code {"text":"..."}}
     */
    public String wrapPlainTextForLark(String rawContent) {
        return String.format("{\"text\": \"%s\"}", escape(rawContent == null ? "" : rawContent));
    }

    /**
     * 发送原始已是 JSON 的 content（与 {@link #wrapPlainTextForLark} 相对）。
     *
     * @param chatType    会话类型
     * @param chatId      chat_id
     * @param messageId   消息 id
     * @param jsonContent 已转义的 JSON content 字符串
     */
    public void sendRawJsonContent(String chatType, String chatId, String messageId, String jsonContent) {
        try {
            if ("p2p".equals(chatType)) {
                larkApiClient.im().message().create(CreateMessageReq.newBuilder()
                        .receiveIdType(ReceiveIdTypeEnum.CHAT_ID.getValue())
                        .createMessageReqBody(CreateMessageReqBody.newBuilder()
                                .receiveId(chatId)
                                .msgType(MsgTypeEnum.MSG_TYPE_TEXT.getValue())
                                .content(jsonContent)
                                .build())
                        .build());
            } else {
                larkApiClient.im().message().reply(ReplyMessageReq.newBuilder()
                        .messageId(messageId)
                        .replyMessageReqBody(ReplyMessageReqBody.newBuilder()
                                .content(jsonContent)
                                .msgType("text")
                                .build())
                        .build());
            }
        } catch (Exception e) {
            log.error("im_reply_send_fail messageId={}", messageId, e);
        }
    }

    /**
     * 设置或清除指定用户消息下的机器人「正在输入」状态（企业自建应用 tenant_access_token）。
     *
     * @param messageId 用户消息的 message_id
     * @param typing    true 开启，false 清除
     */
    public void setMessageTypingStatus(String messageId, boolean typing) {
        if (messageId == null || messageId.isBlank()) {
            return;
        }
        try {
            Map<String, Object> body = Map.of("typing_status", typing ? 1 : 0);
            RawResponse resp = larkApiClient.post(
                    "/open-apis/im/v1/messages/" + messageId + "/typing",
                    body,
                    AccessTokenType.Tenant);
            if (resp.getStatusCode() != 200) {
                log.warn("im_typing_http_fail messageId={} httpStatus={}", messageId, resp.getStatusCode());
                return;
            }
            byte[] bytes = resp.getBody();
            if (bytes == null || bytes.length == 0) {
                return;
            }
            String json = new String(bytes, StandardCharsets.UTF_8);
            if (!json.contains("\"code\":0") && !json.contains("\"code\": 0")) {
                log.warn("im_typing_api_fail messageId={} bodySnippet={}", messageId, truncateForLog(json, 500));
            }
        } catch (Exception e) {
            log.debug("im_typing_fail messageId={}", messageId, e);
        }
    }

    /**
     * 发送单段纯文本（无「AI 回复/用户指令」装饰），用于短时进度或首包附和。
     *
     * @param chatType  会话类型
     * @param chatId    chat_id
     * @param messageId 用户消息 id
     * @param text      展示文案
     */
    public void sendShortImText(String chatType, String chatId, String messageId, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        sendRawJsonContent(chatType, chatId, messageId, wrapPlainTextForLark(text));
    }

    private static String escape(String content) {
        return content.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\f", "\\f")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static String truncateForLog(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "…";
    }
}
