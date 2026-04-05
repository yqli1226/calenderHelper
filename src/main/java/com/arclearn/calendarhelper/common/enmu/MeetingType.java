package com.arclearn.calendarhelper.common.enmu;

// 会议类型枚举
public enum MeetingType {
    ONE_ON_ONE("一对一会议"),
    TEAM_MEETING("团队会议"),
    DEPARTMENT_MEETING("部门会议"),
    COMPANY_WIDE("公司全员会议"),
    CLIENT_MEETING("客户会议"),
    VENDOR_MEETING("供应商会议"),
    INTERVIEW("面试"),
    BRAINSTORMING("头脑风暴"),
    PLANNING("计划会议"),
    REVIEW("评审会议"),
    RETROSPECTIVE("回顾会议"),
    TRAINING("培训会议"),
    VIDEO_CONFERENCE("视频会议"),
    AUDIO_CONFERENCE("音频会议"),
    HYBRID_MEETING("混合会议"),
    QUICK_SYNC("快速同步"),
    STANDUP("站立会议");

    private final String displayName;

    MeetingType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}