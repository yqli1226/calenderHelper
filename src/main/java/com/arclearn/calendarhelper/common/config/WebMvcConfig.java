package com.arclearn.calendarhelper.common.config;

import com.arclearn.calendarhelper.web.interceptor.JwtInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring MVC 配置：注册 JWT 拦截器
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Autowired
    private JwtInterceptor jwtInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/**") // 拦截所有接口
                .excludePathPatterns( // 放行以下接口（无需 JWT）
                        "/feishu/auth/**",
                        "/feishu/auth/auto-auth",  // 飞书授权引导
                        "/feishu/auth/callback",   // 飞书授权回调
                        "/feishu/auth/refresh-jwt",// 刷新 JWT
                        "/feishu/webhook/calendar/**", // 飞书事件订阅回调（无 JWT）
                        "/error"                   // 错误页
                );
    }

    @Bean
    public com.lark.oapi.Client larkClient(@Value("${spring.feishu.app-id}") String appId,
                                           @Value("${spring.feishu.app-secret}") String appSecret) {
        // 专门用于调用飞书 API（如发送消息）
        return com.lark.oapi.Client.newBuilder(appId, appSecret).build();
    }
}