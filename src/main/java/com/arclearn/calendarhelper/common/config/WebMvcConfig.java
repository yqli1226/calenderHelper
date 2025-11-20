package com.arclearn.calendarhelper.common.config;

import com.arclearn.calendarhelper.web.interceptor.JwtInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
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
                        "/feishu/auth/auto-auth",  // 飞书授权引导
                        "/feishu/auth/callback",   // 飞书授权回调
                        "/feishu/auth/refresh-jwt",// 刷新 JWT
                        "/error"                   // 错误页
                );
    }
}