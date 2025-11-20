package com.arclearn.calendarhelper.utils.context;

/**
 * 存储当前请求的用户 ID（飞书 open_id）
 */
public class UserContext {
    private static final ThreadLocal<String> USER_ID_CONTEXT = new ThreadLocal<>();

    // 设置当前用户 ID（拦截器中调用）
    public static void setCurrentUserId(String userId) {
        USER_ID_CONTEXT.set(userId);
    }

    // 获取当前用户 ID（业务逻辑中调用）
    public static String getCurrentUserId() {
        String userId = USER_ID_CONTEXT.get();
        if (userId == null) {
            throw new IllegalStateException("当前用户未授权（无有效 JWT）");
        }
        return userId;
    }

    // 清除 ThreadLocal（避免内存泄漏）
    public static void clear() {
        USER_ID_CONTEXT.remove();
    }
}