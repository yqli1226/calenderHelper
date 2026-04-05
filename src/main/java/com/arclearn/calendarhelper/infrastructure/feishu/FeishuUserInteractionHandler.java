package com.arclearn.calendarhelper.infrastructure.feishu;

import com.google.gson.JsonParser;
import com.lark.oapi.Client;
import com.lark.oapi.core.request.RequestOptions;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.service.im.v1.model.CreateMessageReq;
import com.lark.oapi.service.im.v1.model.CreateMessageReqBody;
import com.lark.oapi.service.im.v1.model.CreateMessageResp;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;

/**
 * 飞书用户交互处理器。
 * <p>
 * 主要逻辑：向用户单聊推送授权引导卡片，并在按钮中提供授权入口。
 * 异常处理：发送失败时仅记录日志，不阻塞主消息处理链路。
 * </p>
 */
@Component
@Slf4j
public class FeishuUserInteractionHandler {
    @Autowired
    private Client larkClient;

    @Value("${spring.feishu.app-id}")
    private String appId;

    @Value("${spring.feishu.redirect-uri}")
    private String redirectUri;

    @Value("${spring.feishu.base-url}")
    private String feishuBaseUrl;

    /**
     * 推送授权引导卡片（激活服务）。
     *
     * @param openId 飞书用户 open_id，用于定向发送卡片并作为 state 透传
     */
    public void sendActivationCard(String openId) {
        try {
            // 1. 构建授权引导交互卡片的JSON（应用授权卡片）
            String cardJson = buildActivationCardJson(openId);

            // 2. 构造发送消息的请求参数
            CreateMessageReq req = CreateMessageReq.newBuilder()
                    // 接收类型：open_id（对应用户openId），也可填user_id/email等
                    .receiveIdType("open_id")
                    .createMessageReqBody(CreateMessageReqBody.newBuilder()
                            // 接收人openId
                            .receiveId(openId)
                            // 消息类型：interactive（交互卡片）
                            .msgType("interactive")
                            // 卡片内容（JSON字符串）
                            .content(cardJson)
                            .build())
                    .build();

            // 3. 调用飞书API发送卡片（自动处理token刷新）
            CreateMessageResp resp = larkClient.im().v1().message().create(req);

            // 4. 响应结果校验
            if (!resp.success()) {
                System.out.println(String.format("code:%s,msg:%s,reqId:%s, resp:%s",
                        resp.getCode(), resp.getMsg(), resp.getRequestId(), Jsons.createGSON(true, false).toJson(JsonParser.parseString(new String(resp.getRawResponse().getBody(), StandardCharsets.UTF_8)))));
                return;
            }

            log.info("授权卡片发送成功 [openId: {}]，消息ID：{}", openId, resp.getData().getMessageId());

        } catch (Exception e) {
            log.error("发送授权卡片异常 [openId: {}]", openId, e);
        }
    }

    /**
     * 构建授权引导卡片的JSON结构（可根据你的需求自定义）
     * 示例：包含标题、描述、授权按钮（跳转授权页/触发回调）
     *
     * @param openId 用户 open_id，用作授权 state，便于回调追踪来源会话
     * @return 飞书交互卡片 JSON 字符串
     */
    private String buildActivationCardJson(String openId) {
        String authUrl = feishuBaseUrl + "/feishu/auth/auto-auth?state="
                + URLEncoder.encode(openId == null ? "" : openId, StandardCharsets.UTF_8);
        // 卡片JSON模板（飞书交互卡片标准格式）
        return """
                {
                    "schema": "2.0",
                    "config": {
                        "update_multi": true,
                        "style": {
                            "text_size": {
                                "normal_v2": {
                                    "default": "normal",
                                    "pc": "normal",
                                    "mobile": "heading"
                                }
                            }
                        }
                    },
                    "body": {
                        "direction": "vertical",
                        "elements": [
                            {
                                "tag": "img",
                                "img_key": "img_v2_9dd98485-2900-4d65-ada9-e31d1408dcfg",
                                "preview": true,
                                "transparent": false,
                                "scale_type": "fit_horizontal",
                                "margin": "0px 0px 0px 0px"
                            },
                            {
                                "tag": "markdown",
                                "content": "您好！为了能为您提供**精准的日程安排、会议预约及签到管理**服务，我们需要获取您的日历操作授权。",
                                "text_align": "left",
                                "text_size": "normal_v2",
                                "margin": "0px 0px 0px 0px"
                            },
                            {
                                "tag": "div",
                                "text": {
                                    "tag": "plain_text",
                                    "content": "激活后，我将化身为您的私人助理，帮您高效打理每一天。我们严格遵守隐私协议，您的日历数据仅用于为您提供助理服务。",
                                    "text_size": "normal_v2",
                                    "text_align": "left",
                                    "text_color": "default"
                                },
                                "margin": "0px 0px 0px 0px"
                            },
                            {
                                "tag": "column_set",
                                "columns": [
                                    {
                                        "tag": "column",
                                        "width": "auto",
                                        "elements": [
                                            {
                                                "tag": "button",
                                                "text": {
                                                    "tag": "plain_text",
                                                    "content": "立即激活"
                                                },
                                                "type": "primary_filled",
                                                "width": "220px",
                                                "size": "medium",
                                                "behaviors": [
                                                    {
                                                        "type": "open_url",
                                                        "default_url": "%s",
                                                        "pc_url": "%s",
                                                        "ios_url": "%s",
                                                        "android_url": "%s"
                                                    }
                                                ]
                                            },
                                            {
                                                "tag": "button",
                                                "text": {
                                                    "tag": "plain_text",
                                                    "content": "暂不开启"
                                                },
                                                "type": "default",
                                                "width": "220px",
                                                "size": "medium"
                                            }
                                        ],
                                        "direction": "horizontal",
                                        "vertical_align": "top"
                                    }
                                ]
                            }
                        ]
                    },
                    "header": {
                        "title": {
                            "tag": "plain_text",
                            "content": "🚀 开启您的智能日历助手"
                        },
                        "subtitle": {
                            "tag": "plain_text",
                            "content": ""
                        },
                        "template": "blue"
                    }
                }
                """.formatted(authUrl, authUrl, authUrl, authUrl);
    }


}
