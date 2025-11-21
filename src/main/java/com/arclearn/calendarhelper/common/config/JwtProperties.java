package com.arclearn.calendarhelper.common.config;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 绑定 application.yml 中的 JWT 配置
 */
@Component
@ConfigurationProperties(prefix = "jwt")
@Data
public class JwtProperties {

    @Value("${spring.jwt.secret-key}")
    private String secretKey;        // JWT 密钥
    @Value("${spring.jwt.access-token-expire}")
    private Long accessTokenExpire;  // AccessToken 过期时间（毫秒）
    @Value("${spring.jwt.refresh-token-expire}")
    private Long refreshTokenExpire; // RefreshToken 过期时间（毫秒）
    @Value("${spring.jwt.token-prefix}")
    private String tokenPrefix;      // Token 前缀（如 "Bearer "）
    @Value("${spring.jwt.header}")
    private String header;           // 请求头字段名

}