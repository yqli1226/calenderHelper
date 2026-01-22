package com.arclearn.calendarhelper.common.config;

import com.arclearn.calendarhelper.infrastructure.feishu.FeishuMessageHandler;
import com.arclearn.calendarhelper.infrastructure.feishu.FeishuUserInteractionHandler;
import com.arclearn.calendarhelper.infrastructure.memory.repository.UserAuthStatusRepository;
import com.arclearn.calendarhelper.web.service.UserTokenService;
import com.lark.oapi.event.EventDispatcher;
import com.lark.oapi.service.im.ImService;
import com.lark.oapi.service.im.v1.model.P2ChatAccessEventBotP2pChatEnteredV1;
import com.lark.oapi.service.im.v1.model.P2MessageReceiveV1;
import com.lark.oapi.ws.Client; // 长连接客户端（别名冲突时可全类名使用）
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@ConfigurationProperties(prefix = "spring.feishu")
@Data
@Slf4j
public class LarkWsComponent {
    private String appId;
    private String appSecret;
    // 长连接客户端（单例，接收事件）
    private Client larkWsClient;

    @Autowired
    private FeishuMessageHandler feishuMessageHandler;

    @Autowired
    private FeishuUserInteractionHandler feishuUserInteractionHandler;

    @Autowired
    private UserTokenService userTokenService;

    @Autowired
    private UserAuthStatusRepository userAuthStatusRepository;

    /**
     * 初始化事件分发器（包含消息处理逻辑，此时已完成LLM和larkApiClient的注入）
     */
    @PostConstruct
    public void initEventDispatcher() {
        // 初始化实例化的事件分发器（不再是static）
        // 1. 定义事件分发器，将解析逻辑交给 handler
        EventDispatcher eventDispatcher = EventDispatcher.newBuilder(appId, appSecret)
                .onP2MessageReceiveV1(new ImService.P2MessageReceiveV1Handler() {
                    @Override
                    public void handle(P2MessageReceiveV1 event) {
                        // 逻辑路由：只过滤文本消息
                        if ("text".equals(event.getEvent().getMessage().getMessageType())) {
                            feishuMessageHandler.handleTextMessage(event);
                        }
                        else {
                            feishuMessageHandler.handleNonTextMessage(event);
                        }
                    }
                })
                .onP2ChatAccessEventBotP2pChatEnteredV1(
                        new ImService.P2ChatAccessEventBotP2pChatEnteredV1Handler() {
                            @Override
                            public void handle(P2ChatAccessEventBotP2pChatEnteredV1 event) {
                                String openId = event.getEvent().getOperatorId().getOpenId();

                                // 防止重复检查，5分钟内只检查一次, 需要搭配15分钟软过期使用
                                if (!userAuthStatusRepository.trySetCheckLock(openId, Duration.ofMinutes(5))) {
                                    log.debug("用户 {} 5分钟内已检查过，跳过", openId);
                                    return;
                                }

                                try {
                                    // 尝试获取，如果不存在或无法刷新会抛出异常
                                    userTokenService.getValidAccessToken(openId);
                                    log.info("用户 {} 身份有效，无需重复授权", openId);
                                } catch (Exception e) {
                                    log.warn("用户 {} 身份失效，准备发送授权引导: {}", openId, e.getMessage());
                                    // 发送消息卡片逻辑
                                    feishuUserInteractionHandler.sendActivationCard(openId);
                                }
                                // 可以在用户进入时主动打招呼，或者留空
                                log.info("用户进入了对话框");
                            }

                        })
                .build();

        // 2. 启动长连接线程
        startWsClient(eventDispatcher);
    }

    // Spring初始化完成后启动长连接（依赖初始化好的eventDispatcher）
    public void startWsClient(EventDispatcher eventDispatcher) {
        // 启动独立线程，避免阻塞Spring启动
        new Thread(() -> {
            try {
                // 初始化长连接客户端，传入实例化的eventDispatcher
                larkWsClient = new Client.Builder(appId, appSecret)
                        .eventHandler(eventDispatcher) // 使用实例属性，不再是静态EVENT_HANDLER
                        .build();

                log.info("🚀 飞书长连接组件启动成功 [AppId: {}]", appId);
                larkWsClient.start(); // 阻塞线程，保持长连接
            } catch (Exception e) {
                // 记录完整堆栈，去掉 printStackTrace
                log.error("❌ 飞书长连接运行中发生异常 [AppId: {}]", appId, e);
            } catch (Throwable t) {
                log.error("🚨 飞书长连接发生严重系统错误", t);
            }
        }, "lark-ws-thread").start();
    }

}