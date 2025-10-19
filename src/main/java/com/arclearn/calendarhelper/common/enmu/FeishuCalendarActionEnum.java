package com.arclearn.calendarhelper.common.enmu;

import lombok.Getter;

@Getter
public enum FeishuCalendarActionEnum {
    CREATE("create", "创建日程"),
    QUERY("query", "查询日程"),
    UPDATE("update", "更新日程"),
    DELETE("delete", "删除日程");

    private final String name;
    private final String desc;

    FeishuCalendarActionEnum(String name, String desc) {
        this.name = name;
        this.desc = desc;
    }
}
