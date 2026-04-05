package com.arclearn.calendarhelper.infrastructure.feishu;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 将助手自然语言回复组装为飞书交互卡片（schema 2.0）的 {@code content} JSON，供 {@code msg_type=interactive} 发送。
 * <p>
 * 正文使用卡片内 {@code markdown} 元素，以支持模型常见的 **加粗**、列表、引用等 Markdown 子集在客户端渲染；
 * 具体能力与边界以飞书开放平台文档为准。超长正文会做截断，避免超出接口限制。
 */
public final class FeishuAssistantReplyCardBuilder {

    private static final Gson GSON = new Gson();
    private static final int MAX_MARKDOWN_RUNE_LENGTH = 12_000;
    private static final int MAX_USER_PREVIEW_CHARS = 240;

    private FeishuAssistantReplyCardBuilder() {
    }

    /**
     * 构建 {@link com.lark.oapi.service.im.v1.model.CreateMessageReqBody} /
     * {@link com.lark.oapi.service.im.v1.model.ReplyMessageReqBody} 所需的 {@code content} 字符串。
     *
     * @param aiReply   模型回复（建议已做渠道卫生处理），可为 null
     * @param userInput 用户本轮原文，用于卡片内弱展示；可为 null
     * @return 飞书 interactive 消息的 content JSON
     */
    public static String buildInteractiveContentJson(String aiReply, String userInput) {
        String bodyMd = normalizeAssistantBody(aiReply);
        String preview = compactUserPreview(userInput);

        Map<String, Object> card = new LinkedHashMap<>();
        card.put("schema", "2.0");

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("update_multi", true);
        Map<String, Object> style = new LinkedHashMap<>();
        Map<String, Object> textSize = new LinkedHashMap<>();
        Map<String, String> normalV2 = new LinkedHashMap<>();
        normalV2.put("default", "normal");
        normalV2.put("pc", "normal");
        normalV2.put("mobile", "heading");
        textSize.put("normal_v2", normalV2);
        style.put("text_size", textSize);
        config.put("style", style);
        card.put("config", config);

        card.put("header", buildHeader());

        List<Object> elements = new ArrayList<>();
        if (!preview.isEmpty()) {
            elements.add(markdownElement("> **您说：** " + preview));
        }
        elements.add(markdownElement(bodyMd));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("direction", "vertical");
        body.put("elements", elements);
        card.put("body", body);

        return GSON.toJson(card);
    }

    private static Map<String, Object> buildHeader() {
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("template", "wathet");
        header.put("title", plainTextElement("日历助手"));
        header.put("subtitle", plainTextElement("本轮回复"));
        return header;
    }

    private static Map<String, Object> plainTextElement(String content) {
        Map<String, Object> el = new LinkedHashMap<>();
        el.put("tag", "plain_text");
        el.put("content", content == null ? "" : content);
        return el;
    }

    private static Map<String, Object> markdownElement(String content) {
        Map<String, Object> el = new LinkedHashMap<>();
        el.put("tag", "markdown");
        el.put("content", content == null ? "" : content);
        el.put("text_align", "left");
        el.put("text_size", "normal_v2");
        el.put("margin", "0px 0px 0px 0px");
        return el;
    }

    private static String normalizeAssistantBody(String aiReply) {
        if (aiReply == null || aiReply.isBlank()) {
            return "_（本轮无正文）_";
        }
        String t = aiReply.strip();
        if (t.length() > MAX_MARKDOWN_RUNE_LENGTH) {
            return t.substring(0, MAX_MARKDOWN_RUNE_LENGTH) + "\n\n_（已截断，内容过长）_";
        }
        return t;
    }

    /**
     * 将用户原文压成单行预览，降低在引用区内注入换行 / 干扰 Markdown 的概率。
     *
     * @param userInput 用户输入
     * @return 预览文本，可能为空
     */
    private static String compactUserPreview(String userInput) {
        if (userInput == null || userInput.isBlank()) {
            return "";
        }
        String oneLine = userInput.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').strip();
        if (oneLine.length() > MAX_USER_PREVIEW_CHARS) {
            return oneLine.substring(0, MAX_USER_PREVIEW_CHARS) + "…";
        }
        return oneLine;
    }
}
