package com.arclearn.calendarhelper.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 飞书开放平台 Lark SDK {@link com.lark.oapi.Client} 的 Bean 封装。
 * <p>
 * 使用与 OAuth、卡片等相同的 {@code spring.feishu.app-id} / {@code spring.feishu.app-secret} 配置。
 * </p>
 *
 * @throws IllegalStateException 当 appId 或 appSecret 未配置时抛出
 */
@Component
public class FeishuWebConfig {

    private final com.lark.oapi.Client client;

    /**
     * 使用 {@code spring.feishu} 下的应用凭证构建 Lark 客户端。
     *
     * @param appId     飞书应用 App ID（与 spring.feishu.app-id 一致）
     * @param appSecret 飞书应用 App Secret（与 spring.feishu.app-secret 一致）
     */
    public FeishuWebConfig(@Value("${spring.feishu.app-id}") String appId,
                           @Value("${spring.feishu.app-secret}") String appSecret) {
        if (appId == null || appSecret == null || appId.isBlank() || appSecret.isBlank()) {
            throw new IllegalStateException("Missing spring.feishu.app-id or spring.feishu.app-secret in config!");
        }
        this.client = com.lark.oapi.Client.newBuilder(appId, appSecret).build();
    }

    /**
     * 返回 Lark OpenAPI 客户端实例。
     *
     * @return 已初始化的 {@link com.lark.oapi.Client}
     */
    public com.lark.oapi.Client getClient() {
        return client;
    }
}
