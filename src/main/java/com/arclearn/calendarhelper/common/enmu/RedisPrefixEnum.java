package com.arclearn.calendarhelper.common.enmu;

import lombok.Getter;

/**
 * 业务 Redis 键前缀枚举；完整说明、TTL 与扩展规则见 {@code docs/Redis键前缀管理.md}。
 * <p>
 * 命名建议：{@code calendar:<子域>:<资源>:}，避免与飞书 SDK 或其它服务硬编码键冲突。
 */
@Getter
public enum RedisPrefixEnum {
    /** 飞书用户 access_token 缓存 */
    FEISHU_USER_TOKEN("feishu_token:"),
    /** 飞书用户 refresh_token 缓存 */
    FEISHU_REFRESH_TOKEN("feishu_refresh_token:"),

    /**
     * LangChain 滑动窗口会话记忆（JSON 列表），后缀为 {@code memoryId}（IM 场景即 open_id）。
     */
    CALENDAR_WM_SESSION("calendar:wm:session:"),

    /**
     * ReAct 单条 IM 消息的工具链工作区快照（JSON），后缀为 {@code open_id:message_id}。
     */
    CALENDAR_WM_TRACE("calendar:wm:trace:"),

    /** 授权巡检等短时互斥锁 */
    CALENDAR_AUTH_CHECK_LOCK("calendar:auth_check:lock:");

    private final String prefix;
    RedisPrefixEnum(String prefix) {
        this.prefix = prefix;
    }

}
