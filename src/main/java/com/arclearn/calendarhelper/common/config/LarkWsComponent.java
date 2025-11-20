package com.arclearn.calendarhelper.common.config;

import com.lark.oapi.ws.Client;
import com.lark.oapi.event.EventDispatcher;
import com.lark.oapi.event.cardcallback.P2CardActionTriggerHandler;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.event.cardcallback.P2URLPreviewGetHandler;
import com.lark.oapi.event.cardcallback.model.*;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;


@Component
public class LarkWsComponent {
    @Value("${spring.feishu.client-id}")
    private String appId ;
    @Value("${spring.feishu.client-secret}")
    private String appSecret ;

    private final EventDispatcher EVENT_HANDLER  = EventDispatcher.newBuilder("","")
            // 监听「卡片回传交互 card.action.trigger」
            .onP2CardActionTrigger(new P2CardActionTriggerHandler() {
                @Override
                public P2CardActionTriggerResponse handle(P2CardActionTrigger event) throws Exception {
                    System.out.printf("[ P2CardActionTrigger access ], data: %s\n", Jsons.DEFAULT.toJson(event.getEvent()));
                    P2CardActionTriggerResponse resp = new P2CardActionTriggerResponse();
                    CallBackToast toast = new CallBackToast();
                    toast.setType("info");
                    toast.setContent("卡片交互成功 from Java SDk");
                    resp.setToast(toast);
                    return resp;
                }
            })
            // 监听「拉取链接预览数据 url.preview.get」
            .onP2URLPreviewGet(new P2URLPreviewGetHandler() {
                @Override
                public P2URLPreviewGetResponse handle(P2URLPreviewGet event) throws Exception {
                    System.out.printf("[ P2URLPreviewGet access ], data: %s\n", Jsons.DEFAULT.toJson(event.getEvent()));
                    P2URLPreviewGetResponse resp = new P2URLPreviewGetResponse();
                    URLPreviewGetInline inline = new URLPreviewGetInline();
                    inline.setTitle("链接预览测试fromJavaSDK");
                    resp.setInline(inline);
                    return resp;

                }
            }).build();
    // 长连接客户端（单例，避免重复创建）
    private Client larkWsClient;

    // Spring初始化完成后启动长连接（@PostConstruct）
    @PostConstruct
    public void startWsClient() {
        // 启动独立线程，避免阻塞Spring启动
        new Thread(() -> {
            try {
                // 初始化客户端
                larkWsClient = new Client.Builder(appId, appSecret)
                        .eventHandler(EVENT_HANDLER)
                        .build();

                System.out.println("飞书长连接（Spring Boot）启动中...");
                larkWsClient.start(); // 阻塞线程，保持长连接
            } catch (Exception e) {
                System.err.println("飞书长连接启动失败：" + e.getMessage());
                e.printStackTrace();
            }
        }, "lark-ws-thread").start();
    }

//    // 项目关闭时关闭长连接（@PreDestroy） 没有提供关闭的方法
//    @PreDestroy
//    public void stopWsClient() {
//        if (larkWsClient != null) {
//            larkWsClient.stop(); // 优雅关闭连接
//            System.out.println("飞书长连接已关闭");
//        }
//    }
}
