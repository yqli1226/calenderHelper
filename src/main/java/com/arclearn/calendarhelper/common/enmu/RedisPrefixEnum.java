package com.arclearn.calendarhelper.common.enmu;

import lombok.Getter;

@Getter
public enum RedisPrefixEnum{
    // 飞书userToken前缀
    FEISHU_USER_TOKEN("feishu_token:"),
    // 飞书refreshToken前缀
    FEISHU_REFRESH_TOKEN("feishu_refresh_token:"),

    CALENDAR_WM_SESSION("calendar:wm:session:"),

    CALENDAR_AUTH_CHECK_LOCK("calendar:auth_check:lock:");

    private final String prefix;
    RedisPrefixEnum(String prefix) {
        this.prefix = prefix;
    }

}
