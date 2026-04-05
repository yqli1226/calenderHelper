package com.arclearn.calendarhelper.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 飞书 IM 文本消息异步处理线程池配置：满足长连接事件需在短时内完成 handle 的要求，重活在后台执行。
 */
@Data
@ConfigurationProperties(prefix = "app.feishu-im.async")
public class FeishuImAsyncProperties {

    /**
     * 核心线程数
     */
    private int corePoolSize = 2;

    /**
     * 最大线程数
     */
    private int maxPoolSize = 8;

    /**
     * 有界队列长度；满时任务将被拒绝（须看日志），避免无界队列撑爆内存。
     */
    private int queueCapacity = 200;

    /**
     * 线程名前缀，便于排查
     */
    private String threadNamePrefix = "feishu-im-";
}
