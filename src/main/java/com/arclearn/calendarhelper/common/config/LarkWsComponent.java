package com.arclearn.calendarhelper.common.config;

import java.util.Map;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.event.EventDispatcher;
import com.lark.oapi.service.im.ImService;
import com.lark.oapi.service.im.v1.enums.MsgTypeEnum;
import com.lark.oapi.service.im.v1.enums.ReceiveIdTypeEnum;
import com.lark.oapi.service.im.v1.model.CreateMessageReq;
import com.lark.oapi.service.im.v1.model.CreateMessageReqBody;
import com.lark.oapi.service.im.v1.model.CreateMessageResp;
import com.lark.oapi.service.im.v1.model.P2MessageReceiveV1;
import com.lark.oapi.service.im.v1.model.ReplyMessageReq;
import com.lark.oapi.service.im.v1.model.ReplyMessageReqBody;
import com.lark.oapi.service.im.v1.model.ReplyMessageResp;
import com.lark.oapi.service.im.v1.model.ext.MessageText;
import com.lark.oapi.ws.Client; // 长连接客户端（别名冲突时可全类名使用）
import dev.langchain4j.model.chat.ChatLanguageModel;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "spring.feishu")
@Data
public class LarkWsComponent {
    private String appId;
    private String appSecret;
    // 长连接客户端（单例，接收事件）
    private Client larkWsClient;

    @Autowired
    private com.lark.oapi.Client larkApiClient;

    @Autowired
    private ChatLanguageModel chatLanguageModel;

    private EventDispatcher eventDispatcher;

    private boolean eventDispatcherInitialized = false; // 关键：防止重复初始化


    @PostConstruct
    public void initAndStartLarkWs() {
        // 步骤1：先初始化事件分发器（确保优先执行，非null）
        initEventDispatcher();

        // 步骤2：再启动长连接（此时eventDispatcher已初始化完成）
        startWsClient();
    }

    /**
     * 初始化事件分发器（包含消息处理逻辑，此时已完成LLM和larkApiClient的注入）
     */
    public void initEventDispatcher() {
        // 初始化实例化的事件分发器（不再是static）
        eventDispatcher = EventDispatcher.newBuilder(appId, appSecret)
                .onP2MessageReceiveV1(new ImService.P2MessageReceiveV1Handler() {
                    @Override
                    public void handle(P2MessageReceiveV1 event) throws Exception {
                        System.out.printf("[ onP2MessageReceiveV1 access ], data: %s\n",
                                Jsons.DEFAULT.toJson(event.getEvent()));
                        /**
                         * 1. 解析用户发送的消息（原有逻辑不变）
                         */
                        String content = event.getEvent().getMessage().getContent();
                        Map<String, String> respContent;
                        String userInput = "";
                        try {
                            respContent = new Gson().fromJson(content, new TypeToken<Map<String, String>>() {
                            }.getType());
                            userInput = respContent.get("text"); // 获取用户输入的文本
                        } catch (JsonSyntaxException e) {
                            userInput = "解析消息失败";
                            respContent = Map.of("text", "解析消息失败，请发送文本消息\nparse message failed, please send text message");
                        }

                        /**
                         * 2. 检查消息类型（原有逻辑不变）
                         */
                        if (!event.getEvent().getMessage().getMessageType().equals("text")) {
                            userInput = "非文本消息";
                            respContent = Map.of("text", "解析消息失败，请发送文本消息\nparse message failed, please send text message");
                        }

                        /**
                         * 3. 核心改造：调用LLM生成AI回复（替代原有固定文本）
                         *    和AiTestController一样，使用chatLanguageModel.generate()
                         */
                        String aiReplyContent;
                        try {
                            // 调用LLM，传入用户输入，生成AI回复
                            aiReplyContent = chatLanguageModel.generate(userInput);
                        } catch (Exception e) {
                            e.printStackTrace();
                            aiReplyContent = "AI 调用失败: " + e.getMessage();
                        }

                        /**
                         * 4. 构建回复消息（使用AI生成的内容）
                         * TODO 测试结束后 只保留交互入口，处理逻辑封装进agent内部
                         */
                        // 拼接纯文本内容（支持\n换行）
                        String plainTextContent = "【AI 回复】：" + aiReplyContent + "\n" + "【Received Message】：" + userInput;
                        // 手动构造飞书要求的JSON字符串 + 特殊字符转义
                        String replyContent = String.format("{\"text\": \"%s\"}", escapeSpecialCharacters(plainTextContent));


                        /**
                         * 5. 私聊回复（使用注入的larkApiClient，原有逻辑不变）
                         */
                        if (event.getEvent().getMessage().getChatType().equals("p2p")) {
                            CreateMessageReq req = CreateMessageReq.newBuilder()
                                    .receiveIdType(ReceiveIdTypeEnum.CHAT_ID.getValue())
                                    .createMessageReqBody(CreateMessageReqBody.newBuilder()
                                            .receiveId(event.getEvent().getMessage().getChatId())
                                            .msgType(MsgTypeEnum.MSG_TYPE_TEXT.getValue())
                                            .content(replyContent)
                                            .build())
                                    .build();
                            try {
                                // 使用实例化的larkApiClient，不再是静态client
                                CreateMessageResp resp = larkApiClient.im().message().create(req);
                                if (resp.getCode() != 0) {
                                    System.out.println(String.format("logId: %s, error response: \n%s",
                                            resp.getRequestId(), Jsons.DEFAULT.toJson(resp.getError())));
                                }
                            } catch (Exception e) {
                                System.out.println(e.getMessage());
                            }
                        } else {
                            /**
                             * 6. 群聊@回复（使用注入的larkApiClient，原有逻辑不变）
                             */
                            ReplyMessageReq req = ReplyMessageReq.newBuilder()
                                    .messageId(event.getEvent().getMessage().getMessageId())
                                    .replyMessageReqBody(ReplyMessageReqBody.newBuilder()
                                            .content(replyContent)
                                            .msgType("text")
                                            .build())
                                    .build();
                            try {
                                ReplyMessageResp resp = larkApiClient.im().message().reply(req);
                                if (resp.getCode() != 0) {
                                    System.out.println(String.format("logId: %s, error response: \n%s", resp.getRequestId(), Jsons.DEFAULT.toJson(resp.getError())));
                                }
                            } catch (Exception e) {
                                System.out.println(e.getMessage());
                            }
                        }
                    }
                })
                .build();

        eventDispatcherInitialized = true;
    }

    // Spring初始化完成后启动长连接（依赖初始化好的eventDispatcher）
    public void startWsClient() {
        // 启动独立线程，避免阻塞Spring启动
        new Thread(() -> {
            try {
                // 初始化长连接客户端，传入实例化的eventDispatcher
                larkWsClient = new Client.Builder(appId, appSecret)
                        .eventHandler(eventDispatcher) // 使用实例属性，不再是静态EVENT_HANDLER
                        .build();

                System.out.println("飞书长连接（Spring Boot）启动中...");
                larkWsClient.start(); // 阻塞线程，保持长连接
            } catch (Throwable t) {
                System.err.println("飞书长连接启动失败：" + t.getMessage());
                t.printStackTrace();
            }
        }, "lark-ws-thread").start();
    }

    // 新增特殊字符转义方法
    private String escapeSpecialCharacters(String content) {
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