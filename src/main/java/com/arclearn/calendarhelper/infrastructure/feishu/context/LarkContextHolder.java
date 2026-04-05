package com.arclearn.calendarhelper.infrastructure.feishu.context;

public class LarkContextHolder {
    private static final ThreadLocal<String> OPEN_ID_HOLDER = new ThreadLocal<>();

    public static void setOpenId(String openId) { OPEN_ID_HOLDER.set(openId); }
    public static String getOpenId() { return OPEN_ID_HOLDER.get(); }
    public static void clear() { OPEN_ID_HOLDER.remove(); }
}