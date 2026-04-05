package com.arclearn.calendarhelper.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 飞书 IM 侧「感知类」体验开关：typing、首包附和、工具阶段进度等，不改变 Agent 结论仅改善等待期反馈。
 */
@Data
@ConfigurationProperties(prefix = "app.feishu-im.ux")
public class FeishuImUxProperties {

    /**
     * 是否对用户消息调用「正在输入」状态 API，并在长耗时期间按间隔续期（飞书约 10s 自动失效）。
     */
    private boolean typingEnabled = true;

    /**
     * typing 续期间隔（秒）；建议 3–9，且小于飞书自动清除时间。
     */
    private int typingRenewalSeconds = 8;

    /**
     * 是否在 Agent 执行前发送一条极短文本「已收到」，避免仅靠 typing 时部分客户端无感（默认关闭以免多一条气泡）。
     */
    private boolean processingAckEnabled = false;

    /**
     * {@link #processingAckEnabled} 为 true 时发送的短文 case。
     */
    private String processingAckText = "已收到，正在处理您的请求…";

    /**
     * 是否在每次新类型工具执行开始时向会话发一条短进度提示（同轮同一工具名只发一次）。
     */
    private boolean toolProgressEnabled = true;
}
