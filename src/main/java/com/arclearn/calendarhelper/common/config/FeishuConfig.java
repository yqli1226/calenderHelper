package com.arclearn.calendarhelper.common.config;

import com.lark.oapi.Client;
import com.lark.oapi.service.calendar.CalendarService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeishuConfig {

//    @Value("${feishu.app-id}")
//    public String appId;
//
//    @Value("${feishu.app-secret}")
//    public String appSecret;
//
//    /**
//     * 初始化飞书客户端
//     */
//    @Bean
//    public Client feishuClient() {
//        return Client.newBuilder(appId, appSecret)
//                .logReqAtDebug(true)  // 调试模式下打印请求日志
//                .build();
//    }
//
//    /**
//     * 日历服务客户端
//     */
//    @Bean
//    public CalendarService calendarClient(Client client) {
//        return client.calendar();
//    }

}
