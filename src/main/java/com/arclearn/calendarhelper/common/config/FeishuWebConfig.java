package com.arclearn.calendarhelper.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class FeishuWebConfig {

    private final com.lark.oapi.Client client;

    /**
     *
     * @param appId
     * @param appSecret
     */
    public FeishuWebConfig(@Value("${feishu.app-id}") String appId,
                           @Value("${feishu.app-secret}") String appSecret) {
        if (appId == null || appSecret == null) {
            throw new IllegalStateException("Missing appId or appSecret in config!");
        }
        this.client = com.lark.oapi.Client.newBuilder(appId, appSecret).build();
    }

    public com.lark.oapi.Client getClient() {
        return client;
    }
}
