package com.arclearn.calendarhelper.web.interceptor;

import com.arclearn.calendarhelper.common.config.JwtProperties;
import com.arclearn.calendarhelper.utils.context.UserContext;
import com.arclearn.calendarhelper.utils.jwt.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Base64;


/**
 * JWT 拦截器：验证 Token 有效性，设置用户上下文
 */
@Component
public class JwtInterceptor implements HandlerInterceptor {

    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private JwtUtil jwtUtil;

    /**
     * 请求前置处理器，用于处理JWT认证
     * @param request 当前HTTP请求对象
     * @param response 当前HTTP响应对象
     * @param handler 请求处理器方法
     * @return 如果验证通过返回true，否则返回false并重定向到授权页
     * @throws Exception 可能抛出的异常
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 1. 从请求头获取 JWT，检查是否存在及格式是否正确
        String tokenHeader = request.getHeader(jwtProperties.getHeader());
        if (tokenHeader == null || !tokenHeader.startsWith(jwtProperties.getTokenPrefix())) {
            // 无有效 JWT，重定向到飞书免登录授权页
            response.sendRedirect("/feishu/auth/auto-auth");
            return false;
        }

        // 2. 提取纯 Token（去掉前缀）
        String token = tokenHeader.replace(jwtProperties.getTokenPrefix(), "").trim();

        // 3. 验证 Token 有效性
        if (!jwtUtil.validateToken(token)) {
            // Token 无效/过期，重定向到授权页
            response.sendRedirect("/feishu/auth/auto-auth");
            return false;
        }

        // 4. 解析 userId，存入上下文（供业务逻辑使用）
        String userId = jwtUtil.parseUserId(token);
        UserContext.setCurrentUserId(userId);

        return true; // 放行请求
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        // 清除 ThreadLocal，避免内存泄漏
        UserContext.clear();
    }
}